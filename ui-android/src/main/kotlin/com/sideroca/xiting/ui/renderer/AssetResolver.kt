package com.sideroca.xiting.ui.renderer

import android.graphics.Bitmap

/** Resolves theme-pack asset paths (e.g. "assets/icons/star.png") to bitmaps. */
fun interface AssetResolver {
    fun loadBitmap(asset: String): Bitmap?
}

class MapAssetResolver(private val assets: Map<String, Bitmap> = emptyMap()) : AssetResolver {
    override fun loadBitmap(asset: String): Bitmap? = assets[asset]
}
