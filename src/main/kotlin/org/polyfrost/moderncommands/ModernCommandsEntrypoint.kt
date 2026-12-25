package org.polyfrost.moderncommands

import net.fabricmc.api.ClientModInitializer
import org.polyfrost.moderncommands.client.ModernCommandsClient

class ModernCommandsEntrypoint : ClientModInitializer {
    override fun onInitializeClient() {
        ModernCommandsClient.initialize()
    }
}
