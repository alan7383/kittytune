package com.alananasss.kittytune.data.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * A complete hand-made palette, dark, light or both, as opposed to one generated from a key colour.
 *
 * Each side is its [ROLES] as `rrggbb`, back to back: Kotlin rather than a resource, so the native build needs no
 * extra resource rule and nothing is read from disk to draw the picker.
 */
class ThemePalette(
    val id: String,
    val name: String,
    /** The side the palette is known for, applied when it is picked. */
    val isDarkFirst: Boolean,
    private val darkHex: String?,
    private val lightHex: String?,
) {
    fun has(isDark: Boolean): Boolean = (if (isDark) darkHex else lightHex) != null

    /** The colour of [role] on the asked side, or on the other one when the palette has only that. */
    fun color(role: String, isDark: Boolean): Color {
        val hex = (if (isDark) darkHex ?: lightHex else lightHex ?: darkHex)!!
        val at = ROLES.indexOf(role) * 6
        return Color(0xFF000000 or hex.substring(at, at + 6).toLong(16))
    }

    /** What a generator starts from when the palette lacks the asked side, and what older versions fall back to. */
    fun seed(isDark: Boolean = isDarkFirst): Color = color("primary", isDark)

    /** [base] with every role this palette defines; [base] itself when it has no such side. */
    fun applyTo(base: ColorScheme, isDark: Boolean): ColorScheme {
        if (!has(isDark)) return base
        fun c(role: String) = color(role, isDark)
        return base.copy(
            primary = c("primary"),
            onPrimary = c("on_primary"),
            primaryContainer = c("primary_container"),
            onPrimaryContainer = c("on_primary_container"),
            inversePrimary = c("inverse_primary"),
            secondary = c("secondary"),
            onSecondary = c("on_secondary"),
            secondaryContainer = c("secondary_container"),
            onSecondaryContainer = c("on_secondary_container"),
            tertiary = c("tertiary"),
            onTertiary = c("on_tertiary"),
            tertiaryContainer = c("tertiary_container"),
            onTertiaryContainer = c("on_tertiary_container"),
            background = c("background"),
            onBackground = c("on_background"),
            surface = c("surface"),
            onSurface = c("on_surface"),
            surfaceVariant = c("surface_variant"),
            onSurfaceVariant = c("on_surface_variant"),
            inverseSurface = c("inverse_surface"),
            inverseOnSurface = c("inverse_on_surface"),
            error = c("error"),
            onError = c("on_error"),
            errorContainer = c("error_container"),
            onErrorContainer = c("on_error_container"),
            outline = c("outline"),
            outlineVariant = c("outline_variant"),
            surfaceBright = c("surface_bright"),
            surfaceDim = c("surface_dim"),
            surfaceContainer = c("surface_container"),
            surfaceContainerHigh = c("surface_container_high"),
            surfaceContainerHighest = c("surface_container_highest"),
            surfaceContainerLow = c("surface_container_low"),
            surfaceContainerLowest = c("surface_container_lowest"),
            surfaceTint = c("primary"),
        ).withDistinctContainers()
    }

    companion object {
        val ROLES = listOf(
            "primary", "on_primary", "primary_container", "on_primary_container",
            "inverse_primary", "secondary", "on_secondary", "secondary_container",
            "on_secondary_container", "tertiary", "on_tertiary", "tertiary_container",
            "on_tertiary_container", "background", "on_background", "surface",
            "on_surface", "surface_variant", "on_surface_variant", "inverse_surface",
            "inverse_on_surface", "error", "on_error", "error_container",
            "on_error_container", "outline", "outline_variant", "surface_bright",
            "surface_dim", "surface_container", "surface_container_high", "surface_container_highest",
            "surface_container_low", "surface_container_lowest",
        )
    }
}

/**
 * Several palettes give one grey to all their accent containers. The dotfiles hardly use those roles, but here they are
 * whole cards and buttons, so each is tinted from its own accent instead of all looking alike.
 */
private fun ColorScheme.withDistinctContainers(): ColorScheme {
    if (setOf(primaryContainer, secondaryContainer, tertiaryContainer).size == 3) return this
    fun container(accent: Color) = lerp(surfaceContainerLow, accent, 0.30f)
    fun on(accent: Color) = lerp(accent, onSurface, 0.55f)
    return copy(
        primaryContainer = container(primary), onPrimaryContainer = on(primary),
        secondaryContainer = container(secondary), onSecondaryContainer = on(secondary),
        tertiaryContainer = container(tertiary), onTertiaryContainer = on(tertiary),
    )
}

/**
 * The bundled palettes. The colour values come from the ii-p3drovfx dotfiles (GPL-3.0, github.com/P3DROVFX/ii-p3drovfx),
 * which took most of them from quickshell-ii-niri; the schemes themselves belong to their respective authors.
 */
object ThemePalettes {
    val all: List<ThemePalette> = listOf(
        ThemePalette(
            "mocha", "Catppuccin Mocha", isDarkFirst = true,
            darkHex = "cba6f71e1e2e45475af5c2e78839eff5c2e71e1e2e45475af5c2e794e2d51e1e2e45475a94e2d51e1e2ecdd6f41e1e2ecdd6f445475abac2decdd6f41e1e2ef38ba81e1e2e45475af38ba86c708645475a31324411111b1e1e2e31324445475a18182511111b",
            lightHex = "8839efffffffdce0e87287fdcba6f7ea76cbffffffdce0e8ea76cb179299ffffffdce0e8179299eff1f54c4f69eff1f54c4f69ccd0da5c5f774c4f69eff1f5d20f39ffffffdce0e8d20f398c8fa1bcc0ccffffffe6e9efe6e9efdce0e8ccd0daf2f4f8ffffff",
        ),
        ThemePalette(
            "nord", "Nord", isDarkFirst = true,
            darkHex = "88c0d02e34405e81ace5e9f05e81ac81a1c12e34405e81ace5e9f0b48ead2e34405e81ace5e9f02e3440eceff42e3440eceff44c566ad8dee9eceff42e3440bf616a2e3440a3545ceceff47b88a14c566a3b42522429333b4252434c5e4c566a2e3440242933",
            lightHex = null,
        ),
        ThemePalette(
            "dracula", "Dracula", isDarkFirst = true,
            darkHex = "bd93f9282a3644475af8f8f2bd93f950fa7b282a3644475af8f8f28be9fd282a3644475af8f8f2282a36f8f8f2282a36f8f8f244475ad6d6cff8f8f2282a36ff5555282a3644475af8f8f2ffb86cf1fa8c44475a1f2029282a3644475a5a5c701f20291b1c24",
            lightHex = null,
        ),
        ThemePalette(
            "tokyo_night", "Tokyo Night", isDarkFirst = true,
            darkHex = "7aa2f71b1e2d415178acc5fa4f69a1bb9af71b1e2d554e78d3bdfa7dcfff1b1e2d425e7baae0ff24283bc0caf524283bc0caf53b4261a9b1d6c0caf524283bf7768e1b1e2d674459faaab9565f893b42614148681f2335292e422f344d3b42611f23351b1e2d",
            lightHex = "2e7de9000000bdcee72755a177aaf19854f1000000d2c6e96241ab007197ffffffb4cbd70e5179e1e2e730509fe1e2e730509fc4c8da30509f30509fe1e2e7f52a65000000e5bdcd952a5e848cb5a8aecbeef0f4d0d5e3dadce4d0d5e3c4c8dae7e8edeef0f4",
        ),
        ThemePalette(
            "gruvbox", "Gruvbox", isDarkFirst = true,
            darkHex = "fabd2f1d20216e5a2ffcd478a27b1ffe80191d20216f4828feb3768ec07c1d20214e5b46b6d6aa282828ebdbb2282828ebdbb2504945d5c4a1ebdbb2282828fb49341d20216e3830fc9c9092837450494545403d1d202132302f3c38365049452524231d2021",
            lightHex = "b57614000000edd8a376531dcfa666af3a03ffffffeccca0723214427b58ffffffd6d9b1365642fbf1c73c3836fbf1c73c3836e0cfa66158503c3836fbf1c79d0006ffffffe8c1a0681215928374d5c4a1fdf8e0ebdbb2f2e5bcebdbb2e0cfa6f6ecc2fdf8e0",
        ),
        ThemePalette(
            "rose_pine", "Rosé Pine", isDarkFirst = true,
            darkHex = "c4a7e71917243a2f45eadff8a88ac2eb6f9219172445202bf8c5d331748f191724183a48add2e0191724e0def4191724e0def4524f67908caae0def4191724eb6f9219172445202bf8c5d36e6a86524f6726233a1f1d2e26233a403d52524f671f1d2e191724",
            lightHex = null,
        ),
        ThemePalette(
            "everforest", "Everforest", isDarkFirst = true,
            darkHex = "a7c080232a2e566656d7e2c56d7d537fbbb3232a2e4a6465c3dfdcd699b6232a2e655a66eccfdd2d353bd3c6aa2d353bd3c6aa475258cbc2a9d3c6aa2d353be67e80232a2e695256f3c3c38592894f585e4f585e232a2e343f443d484d47525830393e232a2e",
            lightHex = "8da101000000e7e5b65c6b2eb5c25a3a94c5000000d6e2dd3a6882df69ba000000f7dadb83557cfdf6e355636afdf6e355636ae0dcc755636a55636afdf6e3f85552000000fcd6c6934d4f939f91bdc3affffbefe6e2ccefebd4e6e2cce0dcc7f4f0d9fffbef",
        ),
        ThemePalette(
            "kanagawa", "Kanagawa", isDarkFirst = true,
            darkHex = "7e9cd81f1f28223249a3d4d56585947fb4ca1f1f282d4f67a3d4d5957fb81f1f283d3d5cd3b8e01f1f28dcd7ba1f1f28dcd7ba54546dc8c093dcd7ba1f1f28e824241f1f2843242bff5d6272716954546d2a2a3716161d2a2a3736364654546d1f1f2816161d",
            lightHex = null,
        ),
        ThemePalette(
            "one_dark", "One Dark", isDarkFirst = true,
            darkHex = "61afef1b1d233c57709ecef63f729bc678dd1b1d235a466bdeb0eb56b6c21b1d2339596398d3d9282c34abb2bf282c34abb2bf3e4451aab1beabb2bf282c34e06c751b1d2362434cedabb05c63703e44514b526321252b2c313a3238423e445121252b1b1d23",
            lightHex = "4078f2000000d5e0f83c5ca383a7f7a626a4ffffffe9d0e9742f780184bc000000c8e2ee1a6385fafafa383a42fafafa383a42dbdbdc5d606a383a42fafafae45649000000f6d9d7974946a0a1a7d4d4d6ffffffe5e5e6f0f0f1e5e5e6dbdbdcf5f5f5ffffff",
        ),
        ThemePalette(
            "solarized", "Solarized", isDarkFirst = true,
            darkHex = "268bd200212b10506d89c0e7195a882aa19800212b12565c88cbc5b5890000212b3b4f2ed2b763002b36a0acac002b36a0acac104552a0acaca0acac002b36dc322fffffff47353cea8786586e752a4f58154c5900232d0736420a3d4a10455201303b00212b",
            lightHex = "268bd2000000d2e1e018659172b4e22aa198000000d3e5d4196d6eb58900000000efe0b667641efdf6e3456169fdf6e3456169ddd6c1456169456169fdf6e3dc322ffffffff6cfbf7c343893a1a1d3cbb5fffcf2e6dfcaeee8d5e6dfcaddd6c1f8f1dcfffcf2",
        ),
        ThemePalette(
            "monokai_pro", "Monokai Pro", isDarkFirst = true,
            darkHex = "ffd86619181a716344ffe69ca68c42ab9df219181a58516ecbc3f778dce819181a48646ba7e8f02d2a2efcfcfa2d2a2efcfcfa403e41c1c0c0fcfcfa2d2a2eff618819181a713f4effa6bd727072403e414a474b221f22343135393639403e41221f2219181a",
            lightHex = "cc7a0a29242af1dcc4835318dea9607058beffffffded5e850417b1c8ca8000000cedfe3225d6ffaf4f229242afaf4f229242addd7d5625d6029242afaf4f2e14775000000f5d1d98e3753a59fa0d3cdccfffbfae5dfddede7e5e5dfddddd7d5f5efedfffbfa",
        ),
        ThemePalette(
            "synthwave84", "Synthwave '84", isDarkFirst = true,
            darkHex = "36f9f62623352a213972f1f8ff7edbff7edb262335492d50ff92dfb084eb2623353a2d5ac792ea262335ffffff262335ffffff495495b0b8e6ffffff262335fe4450262335501b2aff5e5b616eb334294a2a21391e1a292a213934294a495495241b2f1e1a29",
            lightHex = null,
        ),
        ThemePalette(
            "sakura", "Sakura", isDarkFirst = false,
            darkHex = null,
            lightHex = "d4869cffffffffd9e38a4a5affb4c8c9a0a0fffffff5dada6a50508faa8fffffffd5ecd54a5a4afef9f34a3f3ffef9f34a3f3fe8dcd05c50504a3f3ffef9f3c44040ffffffffd5d56a20209a8a8ad0c0b8fffffff5ede5f5ede5efe5dbe8dcd0faf5efffffff",
        ),
        ThemePalette(
            "latte", "Catppuccin Latte", isDarkFirst = false,
            darkHex = "cba6f71e1e2e45475af5c2e78839eff5c2e71e1e2e45475af5c2e794e2d51e1e2e45475a94e2d51e1e2ecdd6f41e1e2ecdd6f445475abac2decdd6f41e1e2ef38ba81e1e2e45475af38ba86c708645475a31324411111b1e1e2e31324445475a18182511111b",
            lightHex = "8839efffffffdce0e87287fdcba6f7ea76cbffffffdce0e8ea76cb179299ffffffdce0e8179299eff1f54c4f69eff1f54c4f69ccd0da5c5f774c4f69eff1f5d20f39ffffffdce0e8d20f398c8fa1bcc0ccffffffe6e9efe6e9efdce0e8ccd0daf2f4f8ffffff",
        ),
        ThemePalette(
            "matrix", "Matrix", isDarkFirst = true,
            darkHex = "00ff41000000003b00ccffcc008f11008f110000000022008fcc8fffffff000000333333ffffff00000000ff4100000000ff411f1f1f008f1100ff41000000ff0000000000330000ffcccc003b000022000d0d0d0000000a0a0a1414141f1f1f050505000000",
            lightHex = null,
        ),
        ThemePalette(
            "oxocarbon", "Oxocarbon", isDarkFirst = true,
            darkHex = "ff7eb60b0b0b674051ffabd0a6527678a9ff0b0b0b3f4d67a7c7ff3ddbd90b0b0b2d5c5c81e8e6161616f2f4f8161616f2f4f8393939dde1e6f2f4f8161616ee53960b0b0b623448f48fbb6f6f6f3939394242421111112626262f2f2f3939391c1c1c0b0b0b",
            lightHex = "ee5396161616fcddea8d385cf48fbb0f62feffffffcfe0ff12409608bdba161616cef2f10e7270ffffff161616ffffff161616dde1e6525252161616ffffffda1e28fffffff8d2d4821a208d8d8dc6c6c6ffffffdde1e6f2f4f8e8ebf0dde1e6f7f8faffffff",
        ),
        ThemePalette(
            "amber_crt", "Amber CRT", isDarkFirst = true,
            darkHex = "ffb0000d0801604103ffcc597a5400e09a000d0801573b03ebbd59ffcc660d0801604a21ffde9c140c02ffb000140c02ffb0002b1d08cc8d00ffb000140c02ff55330d0801602612ff907a9a6a004d350033230a0f09011c12042317062b1d08110a020d0801",
            lightHex = null,
        ),
        ThemePalette(
            "angel", "Angel", isDarkFirst = true,
            darkHex = "e8b8822a1c0e3a2816f8dcc0c49458d4c4aa1e1a14322c22ece0ccb8c4d8141820262e3ad8e4f008070ae6dfd608070ae6dfd62a2630c8c0b4e6dfd608070af0a0902a14103a1c14fcd0c05c54663a344016141a0504061210161a171f221f280c0b0f050406",
            lightHex = "9a6830fffffff8dcc05a3c18e8b8827a6a50ffffffece0cc4a3c28506478ffffffd8e4f02a3a4afdfaf61c1a18fdfaf61c1a18e0d8ce4a46401c1a18fdfaf6b04030fffffffcd0c05a1c108a8078c8c0b4fffffff0ebe4f0ebe4e8e2dae0d8cef8f4eeffffff",
        ),
        ThemePalette(
            "ayu", "Ayu", isDarkFirst = true,
            darkHex = "ffb4540f14195c411effdba1ff8f4039bae60f141914425299e3fcf071780f141957292cffc2c50f1419e6e1cf0f1419e6e1cf303a45b3b1ade6e1cf0f1419ff33330f14195c1212ff99995c6773303a451920270a0e12192027242d36303a450f14190a0e12",
            lightHex = null,
        ),
        ThemePalette(
            "bauhaus", "Bauhaus", isDarkFirst = false,
            darkHex = null,
            lightHex = "d52b1effffffecc5b77e211ae4756d1d4e9effffffc7ccd0193460f2b705141414f2e1b27d610df2ebdd141414f2ebdd141414d9cfba4a453c141414f2ebdda3121affffffe2c0b66313177f7868c9bfa8f8f3e9d6ccb6eae2d1e2d9c6d9cfbaf6f0e4fbf7ee",
        ),
        ThemePalette(
            "blueprint", "Blueprint", isDarkFirst = true,
            darkHex = "ffffff0b3a6e456c97ffffff0b3a6e8fd3ff0b3a6e2c6297b6e2ffffe27a0b3a6e45657affeca90b3a6ef2f6fa0b3a6ef2f6fa1b5290bfd3eaf2f6fa0b3a6eff8a800b3a6e45527bffb5ae9db8d83a659722599a08305c10427a154a851b52900a3462082c55",
            lightHex = null,
        ),
        ThemePalette(
            "braun", "Braun", isDarkFirst = false,
            darkHex = null,
            lightHex = "e2531c000000ebccbb8a3b1cec8f6b6e6c66ffffffd4d1ca4a49455e7a3affffffd0d4c141512cedeae31e1e1cedeae31e1e1cd4d0c655534e1e1e1cedeae3c8331effffffe6c5bc7c2a1d8c8a85c4c0b6f6f4efd2cec4e5e2dadddad1d4d0c6f3f1ebfbfaf6",
        ),
        ThemePalette(
            "cobalt2", "Cobalt2", isDarkFirst = true,
            darkHex = "0088ff1935491227385cb7ff9a5feb9a5feb1935492a1a45b88cfd2affdf1935490e3a357efff5193549ffffff193549ffffff1f4662adb7c9ffffff193549ff0088ffffff450025ff5fb31f46620e1e2e1f46621227381f46622a5a7d5c6b7d193549122738",
            lightHex = null,
        ),
        ThemePalette(
            "cursor", "Cursor", isDarkFirst = true,
            darkHex = "88c0d0181818304850c4e0e86f9ba681a1c1181818303c48bfcfe082d2ce181818304e4cc1e9e7181818e4e4e4181818e4e4e43a3a3aa0a0a0e4e4e4181818e34671181818501828f1a3b85050503a3a3a2626261414142626263030303a3a3a181818141414",
            lightHex = null,
        ),
        ThemePalette(
            "flexoki", "Flexoki", isDarkFirst = true,
            darkHex = "da702c100f0f5c3315f0b894bc52154385be100f0f1b3852b0d1f08b7ec8100f0f3a3554c9c2e8100f0fcecdc3100f0fcecdc3403e3cb7b5accecdc3100f0fd14d41100f0f59211ceb9d966f6e69403e3c2827261c1b1a282726343331403e3c100f0f1c1b1a",
            lightHex = null,
        ),
        ThemePalette(
            "frappe", "Catppuccin Frappé", isDarkFirst = true,
            darkHex = "ef9f76303446626880c6d0f5ef9f76e5c890303446626880c6d0f5babbf1303446626880c6d0f5303446c6d0f5303446c6d0f5626880b5bfe2303446c6d0f5e78284303446626880f2d5cfef9f76e5c890414559292c3c30344651576d626880292c3c232634",
            lightHex = "8839efffffffdce0e87287fdcba6f7ea76cbffffffdce0e8ea76cb179299ffffffdce0e8179299eff1f54c4f69eff1f54c4f69ccd0da5c5f774c4f69eff1f5d20f39ffffffdce0e8d20f398c8fa1bcc0ccffffffe6e9efe6e9efdce0e8ccd0daf2f4f8ffffff",
        ),
        ThemePalette(
            "game_boy", "Game Boy", isDarkFirst = true,
            darkHex = "9bbc0f0f380f3c6412c7d9793062308bac0f0f380f386012c2d37fb03a6effffff433e2fd699b40f380f9fbf190f380f9fbf19214f219fbf199fbf190f380fe0402b000000513f1bee978b6b8c1f3062302a5a2a0b2c0b143f141a481a214f210d320d0a2a0a",
            lightHex = null,
        ),
        ThemePalette(
            "github", "GitHub", isDarkFirst = true,
            darkHex = "58a6ff0d11171f6febffffffbc8cffbc8cff0d11173a1d6ed2a8ff39c5cf0d1117103a3e56d4dd0d1117c9d1d90d1117c9d1d930363d8b949ec9d1d90d1117f851490d1117da3633ff818230363d21262d161b22010409161b2221262d30363d0d1117010409",
            lightHex = null,
        ),
        ThemePalette(
            "gruber_darker", "Gruber Darker", isDarkFirst = true,
            darkHex = "ffdd33101010685e2bffe97aa6902196a6c8101010494e58bbc5db9e95c71010104b4958c0badb181818e4e4ef181818e4e4ef453d419baea5e4e4ef181818f43841101010652d30f9888e52494e453d41484848101010282828343434453d411d1d1d101010",
            lightHex = null,
        ),
        ThemePalette(
            "gruvbox_hard", "Gruvbox Hard", isDarkFirst = true,
            darkHex = "fe8019141617684224feac6aa55310fabd2f14161767552afcd47883a598141617434e4aaec4bc1d2021ebdbb21d2021ebdbb23c3836d5c4a1ebdbb21d2021fb493414161767322cfc8e809283743c383645403d14161728282832302f3c38361a1c1d141617",
            lightHex = "af3a03ffffffead0ad723214cb7f5bb57614000000ebdcb076531d076678ffffffc9d8c4164a54f9f5d73c3836f9f5d73c3836e3d5ab655b533c3836f9f5d79d0006ffffffe7c4ad681215928374d5c4a1fffdf0ebdfbaf2e9c6ebdfbae3d5abf6f1d1fffdf0",
        ),
        ThemePalette(
            "gruvbox_material", "Gruvbox Material", isDarkFirst = true,
            darkHex = "d8a6571b1b1b64533be6c6948c6c397daea31b1b1b485652afcdc7d3869b1b1b1b624a4fe4b6c3282828ddc7a1282828ddc7a145403dbbaa8eddc7a1282828ea69621b1b1b69413ef3aaa57c6f645a524c5a524c1b1b1b32302f3c383645403d2323231b1b1b",
            lightHex = "b47109000000edd7a17e5113cea35f45707affffffd7d7b8415051945e80ffffffe6d4b96c4754fbf1c74f3829fbf1c74f3829e5d5ad6547354f3829fbf1c7c14a4affffffefd0ae853c37a89984ddccabfdf6d9e5d5adf2e5bceee0b7e5d5adf4e8befdf6d9",
        ),
        ThemePalette(
            "gruvbox_soft", "Gruvbox Soft", isDarkFirst = true,
            darkHex = "8ec07c28282855614bc5debb5c7d5183a598282828515953c0d1cbd3869b282828694f54e8c0cb32302febdbb232302febdbb2504945d5c4a1ebdbb232302ffb4934000000753d35fda89d928374665c54665c542828283c383645403d5049452e2c2b282828",
            lightHex = "427b58ffffffcfd0a836564284a992076678ffffffc3ccae164a548f3f71ffffffdec4ad613550f2e5bc3c3836f2e5bc3c3836d5c4a159514b3c3836f2e5bc9d0006ffffffe1b798681215928374bdae93f9f0cfe3d2a6ebdbb2e3d2a6d5c4a1eee0b5f9f0cf",
        ),
        ThemePalette(
            "hazard", "Hazard", isDarkFirst = true,
            darkHex = "ffd1000a0a095f5010ffe159a68800e8e4da0a0a09585652f0ede7ff7a000a0a095f3610ffa959121110f5f2ea121110f5f2ea2b2925bdb8acf5f2ea121110ff3b300a0a095f231eff80788a857a3a373234312c0c0b0a1a191722201d2b29250f0e0d0a0a09",
            lightHex = null,
        ),
        ThemePalette(
            "kodak", "Kodak", isDarkFirst = true,
            darkHex = "fab80a120e0b634911fcd160a27806e30613ffffff5c1414ef6d75f58220120e0b613918f8ae6e1a1410fff4dc1a1410fff4dc33281fd2c2a0fff4dc1a1410ff5a4a120e0b642d24ff94898f7e6243362a3d3025140f0c221a142a201933281f17120e120e0b",
            lightHex = null,
        ),
        ThemePalette(
            "legal_pad", "Legal Pad", isDarkFirst = false,
            darkHex = null,
            lightHex = "2f5fb3ffffffd2d5b12847817897ced9443b000000f4d09985383f6b5b2effffffded596494538fbf3b01f2a44fbf3b01f2a44e6d9854a54701f2a44fbf3b0b3261effffffedca9370282f8a8456d8cc7afffbd9eee293f5eba0eee293e6d985fdf6c2fffbd9",
        ),
        ThemePalette(
            "macchiato", "Catppuccin Macchiato", isDarkFirst = true,
            darkHex = "f5a97f24273a5b6078cad3f5f5a97feed49f24273a5b6078cad3f5b7bdf824273a5b6078cad3f524273acad3f524273acad3f55b6078b8c0e0cad3f524273aed879624273a5b6078f4dbd6f5a97feed49f363a4f1e203024273a494d645b60781e2030181926",
            lightHex = "8839efffffffdce0e87287fdcba6f7ea76cbffffffdce0e8ea76cb179299ffffffdce0e8179299eff1f54c4f69eff1f54c4f69ccd0da5c5f774c4f69eff1f5d20f39ffffffdce0e8d20f398c8fa1bcc0ccffffffe6e9efe6e9efdce0e8ccd0daf2f4f8ffffff",
        ),
        ThemePalette(
            "material_ocean", "Material Ocean", isDarkFirst = true,
            darkHex = "82aaff26323837474fc1d5ff6182b8c792ea2632384a3c57e3c8f589ddff26323832515ec4eeff263238eeffff263238eeffff546e7a90a4aeeeffff263238f07178263238572d30f8b8bc546e7a37474f37474f1e272c37474f455a64546e7a2632381e272c",
            lightHex = null,
        ),
        ThemePalette(
            "melange", "Melange", isDarkFirst = true,
            darkHex = "ebc06d201d1a6b5b40f2d6a0997d47e49b5d201d1a69503beec19aa3a9ce201d1a55545dc4c8e0292522ece1d7292522ece1d7403a36c1a78eece1d7292522d47766201d1a64453de6b0a6867462403a364a433e211e1b34302c3a3531403a362e2a26201d1a",
            lightHex = "a06d00000000e1d7c1725112c1a059bc5c00000000e6d3c1824712465aa4ffffffcfd3e241466cf1f1f154433af1f1f154433ad9d3ce6c574b54433af1f1f1bf0021ffffffe7c1c7831524a98a78d9d3cefaf8f6e1d9d3e9e1dbe1d9d3d9d3ceede8e4faf8f6",
        ),
        ThemePalette(
            "mercury", "Mercury", isDarkFirst = true,
            darkHex = "8da4f51717213442a6a7b6f85266eba7b6f8171721465bd1cdd6fc77becf171721007f95b0dfe8171721dddde5171721dddde53636449d9da8dddde5171721fc92b4171721b0175ffdc2d56363754646551e1e2a10101a1e1e2a27273536364417172110101a",
            lightHex = null,
        ),
        ThemePalette(
            "nothing_os", "Nothing OS", isDarkFirst = true,
            darkHex = "d71921ffffff232326ffffffffffff66666cffffff232326ffffff626268ffffff232326ffffff1b1b1dffffff1b1b1dffffff232326ffffff1b1b1dffffffd71921ffffff232326ffffffa6a6ab77777d2323261414161d1d20202023232326171719111113",
            lightHex = null,
        ),
        ThemePalette(
            "open_code", "OpenCode", isDarkFirst = true,
            darkHex = "fab2830a0a0a323232ffc09f5c9cf55c9cf50a0a0a1e1e1e86e1fc9d7cd80a0a0a282828c099ff0a0a0aeeeeee0a0a0aeeeeee282828808080eeeeee0a0a0ae06c750a0a0a323232ff757f4848483c3c3c1e1e1e0000001414141e1e1e2828280a0a0a000000",
            lightHex = null,
        ),
        ThemePalette(
            "orng", "Orng", isDarkFirst = true,
            darkHex = "ec5b2b0a0a0a552110ee7948c94d24ee79480a0a0a562b1affbfa6fff7f10a0a0a282828ffffff0a0a0aeeeeee0a0a0aeeeeee282828808080eeeeee0a0a0ae06c750a0a0a51272af0b6bb4848483c3c3c1e1e1e0000001414141e1e1e2828280a0a0a000000",
            lightHex = null,
        ),
        ThemePalette(
            "osaka_jade", "Osaka Jade", isDarkFirst = true,
            darkHex = "2dd5b7111c1816453b8cd3cb1faa90d2689c111c184a253775bbb3549e6a111c181e382663b07a111c18c1c497111c18c1c4973d4a449aa88ac1c497111c18ff5345111c185c201bdb9f9c53685b3d4a441a25200d14111a252023372b3d4a44111c180d1411",
            lightHex = null,
        ),
        ThemePalette(
            "poimandres", "Poimandres", isDarkFirst = true,
            darkHex = "5de4c717192236626296eddb3c9481add7ff1719224e5f73cae5fffcc5e917192266596cfdd9f11b1e28e4f0fb1b1e28e4f0fb303340a6accde4f0fb1b1e28d0679d171922583d56e1a0c2767c9d3033403a3f4f171922252b372a30403033401e2130171922",
            lightHex = null,
        ),
        ThemePalette(
            "samurai", "Samurai", isDarkFirst = true,
            darkHex = "c41e3affffff4a0d18ffb3beff6b7a8b85890f0f0f3a3538c8c0c4d4af370f0f0f4a3d15f0d8900f0f0fe8e4e00f0f0fe8e4e0333333c0b8b0e8e4e00f0f0fff44440f0f0f4a1515ffaaaa6b65604a45401a1a1a0808081a1a1a2525253333330f0f0f080808",
            lightHex = null,
        ),
        ThemePalette(
            "teenage_engineering", "Teenage Engineering", isDarkFirst = false,
            darkHex = null,
            lightHex = "ff4f00111111edcab9943308ff8d590071bbffffffbad1de08466e00a651111111badcc9086334e9e9e7111111e9e9e7111111d3d3d14a4a48111111e9e9e7d0021bffffffe4bbbe7a09167a7a78bdbdbbf4f4f2d0d0cee3e3e1dcdcdad3d3d1f1f1efffffff",
        ),
        ThemePalette(
            "thinkpad", "ThinkPad", isDarkFirst = true,
            darkHex = "e2231affffff571e1bec736d9317114f8cc90e0e0e2b3e508db4dc9a9a9a0e0e0e424242bdbdbd161616e8e8e8161616e8e8e82b2b2ba8a8a8e8e8e8161616ff55450e0e0e602d28ff90867c7c7c3a3a3a2e2e2e1010101c1c1c2323232b2b2b1313130e0e0e",
            lightHex = null,
        ),
        ThemePalette(
            "vercel", "Vercel", isDarkFirst = true,
            darkHex = "0070f3000000003e8752a8ff52a8ff52a8ff000000002a5cebf8ff8e4ec6000000401861bf7af0000000ededed000000ededed292929a1a1a1ededed000000e5484d0000005c1d1fff61664545452e2e2e1a1a1a0000001414141a1a1a2929290a0a0a000000",
            lightHex = null,
        ),
        ThemePalette(
            "vesper", "Vesper", isDarkFirst = true,
            darkHex = "ffc7991010105c4837ffe3ccb38b6b99ffe4101010375c52ccfff1a0a0a01010103a3a3ad0d0d0101010ffffff101010ffffff333333a0a0a0ffffff101010ff80801010105c2e2effbfbf4040402828281c1c1c0a0a0a1c1c1c2828283333331010100a0a0a",
            lightHex = null,
        ),
        ThemePalette(
            "zen_burn", "Zenburn", isDarkFirst = true,
            darkHex = "8cd0d33f3f3f3a575993e0e37cb8bbdc8cc33f3f3f5e3c53e8b8d893e0e33f3f3f3d5e60b0f0f33f3f3fdcdccc3f3f3fdcdccc5f5f5fbfbfbfdcdccc3f3f3fcc93933f3f3f573d3ddca3a37f7f7f5f5f5f4f4f4f3838384f4f4f5f5f5f6f6f6f3f3f3f383838",
            lightHex = null,
        ),
        ThemePalette(
            "zen_garden", "Zen Garden", isDarkFirst = true,
            darkHex = "7a9a7a1a1e1a2a3a2aa8c8a85a7a5a9a90801a1e1a3a3530c8c0b08a9aa01a1e1a303a40b8c8d01a1e1ad5dcd51a1e1ad5dcd5404540b0b8b0d5dcd51a1e1ac070701a1e1a402828e0a8a86a756a4a524a252a25121512252a253035304045401a1e1a121512",
            lightHex = null,
        ),
    )

    private val byId = all.associateBy { it.id }

    fun byId(id: String?): ThemePalette? = id?.let(byId::get)
}
