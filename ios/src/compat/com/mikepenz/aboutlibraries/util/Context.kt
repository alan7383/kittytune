package com.mikepenz.aboutlibraries.util

import com.mikepenz.aboutlibraries.Libs

/** Android looks the list up in its resources; here it was given already. */
fun Libs.Builder.withContext(context: android.content.Context): Libs.Builder = withJson("{\"libraries\":[],\"licenses\":{}}")
