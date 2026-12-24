import com.google.devtools.ksp.getVisibility
import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.*

class IosProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment) = IosProcessor(environment.codeGenerator, environment.logger)
}

/**
 * Writes at build time what Gson and Retrofit find by reflection on Android: how to read and write each
 * data class, the implementation of each API interface, and how to make each screen's ViewModel. The compat layer looks them up by class.
 */
class IosProcessor(private val out: CodeGenerator, private val log: KSPLogger) : SymbolProcessor {
    private var done = false

    override fun process(resolver: Resolver): List<KSAnnotated> {
        if (done) return emptyList()
        done = true
        val classes = resolver.getAllFiles().flatMap { it.declarations }.flatMap(::nested).filterIsInstance<KSClassDeclaration>().toList()
        val models = classes.filter { it.isModel() }
        val hidden = models.filter { !it.reachable() }
        hidden.filter { c -> c.parameters().any { it.names().size > 1 || it.annotation("SerializedName") != null } }
            .forEach { log.warn("${it.qualifiedName?.asString()} is private: Gson cannot reach it on iOS") }
        val enums = classes.filter { it.classKind == ClassKind.ENUM_CLASS && it.reachable() }
        val apis = classes.filter { c -> c.classKind == ClassKind.INTERFACE && c.getDeclaredFunctions().any { it.verb() != null } }
        val code = StringBuilder(HEADER)
        (models - hidden.toSet()).forEach { runCatching { model(code, it) }.onFailure { e -> log.warn("No JSON for ${it.simpleName.asString()}: $e") } }
        enums.forEach { e ->
            val entries = e.declarations.filterIsInstance<KSClassDeclaration>().filter { it.classKind == ClassKind.ENUM_ENTRY }
            code.appendLine("    registerEnum(${e.ref()}::class, listOf(${entries.joinToString { x -> "${str(x.annotation("SerializedName")?.arg("value") as? String ?: x.simpleName.asString())} to ${e.ref()}.`${x.simpleName.asString()}`" }}))")
        }
        apis.forEach { code.appendLine("    registerApi(${it.ref()}::class) { Api_${it.simpleName.asString()}(it) }") }
        classes.filter { it.isScreenModel() }.forEach { code.appendLine("    androidx.lifecycle.compat.registerScreenModel(${it.ref()}::class) { ${it.ref()}(${if (it.parameters().isEmpty()) "" else "it"}) }") }
        code.appendLine("}")
        apis.forEach { api(code, it) }
        out.createNewFile(Dependencies(true, *resolver.getAllFiles().toList().toTypedArray()), "com.alananasss.kittytune.generated", "IosReflection")
            .use { it.write(code.toString().toByteArray()) }
        return emptyList()
    }

    private fun nested(d: KSDeclaration): Sequence<KSDeclaration> =
        sequenceOf(d) + if (d is KSClassDeclaration) d.declarations.filterIsInstance<KSClassDeclaration>().flatMap(::nested) else emptySequence()

    private fun KSClassDeclaration.getDeclaredFunctions() = declarations.filterIsInstance<KSFunctionDeclaration>()
    private fun KSClassDeclaration.parameters() = primaryConstructor?.parameters.orEmpty()
    private fun KSClassDeclaration.isModel() = classKind == ClassKind.CLASS && Modifier.DATA in modifiers &&
        parameters().all { it.isVal || it.isVar } && parameters().none { it.type.resolve().isFunctionType }
    /** What Android can make by itself: a ViewModel which wants the application or nothing. */
    private fun KSClassDeclaration.isScreenModel() = classKind == ClassKind.CLASS && Modifier.ABSTRACT !in modifiers && Modifier.OPEN !in modifiers && reachable() &&
        superTypes.any { it.resolve().declaration.qualifiedName?.asString() in setOf("androidx.lifecycle.ViewModel", "androidx.lifecycle.AndroidViewModel") } &&
        parameters().all { it.type.resolve().declaration.qualifiedName?.asString() == "android.app.Application" } && parameters().size <= 1
    private fun KSDeclaration.reachable(): Boolean = getVisibility() != Visibility.PRIVATE && (parentDeclaration?.reachable() ?: true)
    private fun KSClassDeclaration.ref() = qualifiedName!!.asString()
    private fun KSAnnotated.annotation(name: String) = annotations.firstOrNull { it.shortName.asString() == name }
    private fun KSAnnotation.arg(name: String) = arguments.firstOrNull { it.name?.asString() == name }?.value
    private fun str(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

    // The annotation sits on the parameter or on its property, depending on its targets.
    private fun KSValueParameter.annotation(name: String): KSAnnotation? = annotations.firstOrNull { it.shortName.asString() == name }
        ?: ((parent as? KSFunctionDeclaration)?.parentDeclaration as? KSClassDeclaration)?.declarations
            ?.filterIsInstance<KSPropertyDeclaration>()?.firstOrNull { it.simpleName.asString() == this.name?.asString() }?.annotation(name)

    private fun KSValueParameter.names(): List<String> {
        val a = annotation("SerializedName") ?: return listOf(name!!.asString())
        return listOf(a.arg("value") as String) + (a.arg("alternate") as? List<*>).orEmpty().map { it.toString() }
    }

    /** A type that does not resolve is left to the compiler, which names the line that uses it. */
    private fun named(d: KSDeclaration) = d.qualifiedName?.asString() ?: "Any"

    /** The type as source text, with this class's own type parameters replaced by Any?. */
    private fun type(t: KSType, nullable: Boolean = t.isMarkedNullable): String {
        val d = t.declaration
        if (d is KSTypeAlias) return type(d.type.resolve(), nullable)
        if (d is KSTypeParameter) return "Any?"
        val args = t.arguments.map { it.type?.resolve()?.let { a -> type(a) } ?: "*" }
        return named(d) + (if (args.isEmpty()) "" else args.joinToString(", ", "<", ">")) + if (nullable) "?" else ""
    }

    /** An expression giving the runtime type; type parameters come from the `args` in scope. */
    private fun token(t: KSType, params: List<String>): String {
        val d = t.declaration
        if (d is KSTypeAlias) return token(d.type.resolve(), params)
        if (d is KSTypeParameter) return "args[${params.indexOf(d.name.asString())}]"
        val args = t.arguments.map { it.type?.resolve()?.let { a -> token(a, params) } ?: "JType(Any::class)" }
        return "JType(${named(d)}::class" + (if (args.isEmpty()) ")" else ", listOf(${args.joinToString()}))")
    }

    private fun model(code: StringBuilder, c: KSClassDeclaration) {
        val params = c.typeParameters.map { it.name.asString() }
        val stars = if (params.isEmpty()) "" else params.joinToString(", ", "<", ">") { "Any?" }
        val self = c.ref() + stars
        val ps = c.parameters()
        val fields = ps.filter { it.annotation("Transient") == null }
        val adapter = { p: KSValueParameter -> (p.annotation("JsonAdapter")?.arg("value") as? KSType)?.let { "${it.declaration.qualifiedName!!.asString()}()" } ?: "null" }
        val visible = ps.all { p -> c.declarations.filterIsInstance<KSPropertyDeclaration>().first { it.simpleName.asString() == p.name!!.asString() }.getVisibility() != Visibility.PRIVATE }
        if (!visible) { log.warn("${c.ref()} has private properties: no JSON on iOS"); return }
        val own = (c.annotation("JsonAdapter")?.arg("value") as? KSType)?.let { "${it.declaration.qualifiedName!!.asString()}()" } ?: "null"
        code.appendLine("    registerModel(${c.ref()}::class, $own, { o, gson, args ->")
        val allDefaults = ps.all { it.hasDefault }
        if (allDefaults && ps.isNotEmpty()) code.appendLine("        val d = $self()")
        code.appendLine("        $self(")
        ps.forEach { p ->
            val t = p.type.resolve(); val n = p.name!!.asString()
            val missing = if (allDefaults) "d.`$n`" else if (t.isMarkedNullable) "null" else "missing(${token(t, params)}) as ${type(t)}"
            if (p !in fields) code.appendLine("            `$n` = $missing,")
            // An explicit null replaces a nullable default, and only that: Gson leaves primitives alone.
            else if (t.isMarkedNullable && allDefaults) code.appendLine("            `$n` = o.field(${p.names().joinToString { str(it) }}).let { if (it == null) $missing else gson.read(it, ${token(t, params)}, ${adapter(p)}) as ${type(t)} },")
            else code.appendLine("            `$n` = gson.read(o.field(${p.names().joinToString { str(it) }}), ${token(t, params)}, ${adapter(p)}) as ${type(t, true)}${if (t.isMarkedNullable) "" else " ?: $missing"},")
        }
        code.appendLine("        )")
        code.appendLine("    }, { v, gson, args ->")
        code.appendLine("        v as $self")
        code.appendLine("        listOf(${fields.joinToString(",\n            ", "\n            ") { p -> "${str(p.names()[0])} to gson.write(v.`${p.name!!.asString()}`, ${token(p.type.resolve(), params)}, ${adapter(p)})" }})")
        code.appendLine("    })")
    }

    private fun KSFunctionDeclaration.verb() = annotations.firstOrNull { it.shortName.asString() in VERBS }

    private fun api(code: StringBuilder, c: KSClassDeclaration) {
        code.appendLine("\nprivate class Api_${c.simpleName.asString()}(private val retrofit: retrofit2.Retrofit) : ${c.ref()} {")
        c.getDeclaredFunctions().filter { it.isAbstract }.forEach { f ->
            val verb = f.verb() ?: error("${f.simpleName.asString()} has no HTTP method")
            val path = verb.arg("value") as? String ?: ""
            val result = f.returnType!!.resolve()
            code.appendLine("    override ${if (Modifier.SUSPEND in f.modifiers) "suspend " else ""}fun ${f.simpleName.asString()}(${f.parameters.joinToString { "`${it.name!!.asString()}`: ${type(it.type.resolve())}" }}): ${type(result)} {")
            code.appendLine("        val call = retrofit.call(${str(verb.shortName.asString())}, ${str(path)}, ${f.annotation("FormUrlEncoded") != null})")
            (f.annotation("Headers")?.arg("value") as? List<*>).orEmpty().forEach { code.appendLine("        call.header(${str(it.toString().substringBefore(':').trim())}, ${str(it.toString().substringAfter(':').trim())})") }
            f.parameters.forEach { p ->
                val a = p.annotations.first(); val n = "`${p.name!!.asString()}`"; val key = (a.arg("value") as? String).orEmpty(); val encoded = a.arg("encoded") == true
                code.appendLine("        " + when (a.shortName.asString()) {
                    "Url" -> "call.url($n)"
                    "Path" -> "call.path(${str(key)}, $n, $encoded)"
                    "Query" -> "call.query(${str(key)}, $n, $encoded)"
                    "QueryMap" -> "$n.forEach { (k, v) -> call.query(k, v, $encoded) }"
                    "Field" -> "call.field(${str(key)}, $n)"
                    "FieldMap" -> "$n.forEach { (k, v) -> call.field(k, v) }"
                    "Header" -> "call.header(${str(key)}, $n?.toString())"
                    "Body" -> "call.body($n, ${token(p.type.resolve(), emptyList())})"
                    else -> error("Unsupported annotation @${a.shortName.asString()}")
                })
            }
            val wrapped = result.declaration.qualifiedName?.asString() == "retrofit2.Response"
            code.appendLine("        @Suppress(\"UNCHECKED_CAST\")")
            code.appendLine(if (wrapped) "        return call.response(${token(result.arguments[0].type!!.resolve(), emptyList())}) as ${type(result)}" else "        return call.body(${token(result, emptyList())}) as ${type(result)}")
            code.appendLine("    }")
        }
        code.appendLine("}")
    }

    private companion object {
        val VERBS = setOf("GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS")
        const val HEADER = """@file:Suppress("UNCHECKED_CAST", "USELESS_ELVIS", "USELESS_CAST", "DEPRECATION", "UNUSED_VARIABLE", "REDUNDANT_NULLABLE", "UNUSED_ANONYMOUS_PARAMETER")
@file:OptIn(kotlin.ExperimentalStdlibApi::class)

package com.alananasss.kittytune.generated

import com.google.gson.internal.*

// Runs when the framework loads, before any screen: the shared code cannot name this target-specific file.
@Suppress("DEPRECATION")
@kotlin.native.EagerInitialization
private val registered: Unit = registerAll()

private fun registerAll() {
"""
    }
}
