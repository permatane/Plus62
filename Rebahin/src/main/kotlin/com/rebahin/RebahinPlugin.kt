package com.rebahin

import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin

@CloudstreamPlugin
class RebahinPlugin : BasePlugin() {
    override fun load() {
        registerMainAPI(Rebahin())
    }
}
