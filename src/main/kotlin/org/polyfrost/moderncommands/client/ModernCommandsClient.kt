package org.polyfrost.moderncommands.client

import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger

object ModernCommandsClient {
    val logger: Logger = LogManager.getLogger("ModernCommands")

    @JvmStatic
    fun initialize() {
        ModernCommandsConfig.preload()
        logger.info("Initialized Modern Commands.")
    }
}
