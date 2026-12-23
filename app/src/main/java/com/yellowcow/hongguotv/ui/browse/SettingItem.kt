package com.yellowcow.hongguotv.ui.browse

data class SettingItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val toggled: Boolean? = null,
)
