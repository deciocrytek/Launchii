package com.oneuiclone.home.settings

abstract class EditionSettingsPage : OneUiPage() {
    protected abstract val section: String
    protected val homeAppsSummary = "Apps screen grid, lock and new apps"
    protected fun leftPageCard() = Unit
    protected fun updateRow() = Unit
}

@Suppress("UNUSED_PARAMETER")
internal fun editionSettings(app: String): List<SettingsIndex.Entry> = emptyList()
