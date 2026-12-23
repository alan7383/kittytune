package com.google.gson.annotations

@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY, AnnotationTarget.VALUE_PARAMETER)
annotation class SerializedName(val value: String, val alternate: Array<String> = [])
