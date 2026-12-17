package com.danielealbano.androidremotecontrolmcp.core.assistant

import com.danielealbano.androidremotecontrolmcp.core.routing.DualLaneDispatcher
import com.danielealbano.androidremotecontrolmcp.core.routing.toRoutingConfig
import com.danielealbano.androidremotecontrolmcp.core.settings.SwitchboardSettingsRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads the saved cloud key and runs [ControlAssistant] against that endpoint.
 * A blank key returns [AssistantReply.MissingCloudKey] and does not call the network.
 */
@Singleton
class SwitchboardAssistant
    @Inject
    constructor(
        private val tools: PhoneControlTools,
        private val dispatcher: DualLaneDispatcher,
        private val settings: SwitchboardSettingsRepository,
    ) {
        suspend fun ask(userText: String): AssistantReply {
            val snapshot = settings.readSnapshot()
            if (snapshot.cloudApiKey.isBlank()) return AssistantReply.MissingCloudKey
            val config = snapshot.toRoutingConfig()
            return ControlAssistant(
                tools = tools,
                complete = { messages, schemas -> dispatcher.completeChat(messages, schemas, config) },
                sanitize = dispatcher::sanitizeSchemaForXai,
                cloudKeyPresent = { true },
            ).ask(userText)
        }
    }
