package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface DristyRoute {
    @Serializable data object Splash : DristyRoute
    @Serializable data object Onboarding : DristyRoute
    @Serializable data object Home : DristyRoute
    @Serializable data object ServerList : DristyRoute
    @Serializable data class AddEditServer(
        val serverId: String? = null,
        val ec2Preset: Boolean = false,
        val prefilledKeyId: String? = null
    ) : DristyRoute
    @Serializable data class SshAuth(val sessionId: String) : DristyRoute
    @Serializable data object PemKeyImport : DristyRoute
    @Serializable data class Terminal(val sessionId: String? = null) : DristyRoute
    @Serializable data object SessionManager : DristyRoute
    @Serializable data class Sftp(val serverId: String? = null) : DristyRoute
    @Serializable data object Monitoring : DristyRoute
    @Serializable data class PortForwarding(val serverId: String? = null) : DristyRoute
    @Serializable data object AiAssistant : DristyRoute
    @Serializable data object ConnectionHistory : DristyRoute
    @Serializable data object Settings : DristyRoute
    @Serializable data object SecurityVault : DristyRoute
}
