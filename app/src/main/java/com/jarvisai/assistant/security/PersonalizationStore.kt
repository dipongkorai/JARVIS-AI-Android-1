package com.jarvisai.assistant.security

import com.jarvisai.assistant.domain.PersonalizationDefaults
import com.jarvisai.assistant.domain.PersonalizationSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keystore-backed personalization storage. Reuses the existing AES-256-GCM vault so the
 * preferred name and address toggle are encrypted at rest like the provider credentials.
 */
class PersonalizationStore(private val secretStore: SecretStore) {

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<PersonalizationSettings> = _settings.asStateFlow()

    fun current(): PersonalizationSettings = _settings.value

    fun setPreferredName(name: String) {
        val trimmed = name.trim()
        secretStore.writeSecret(
            SLOT_PREFERRED_NAME,
            if (trimmed.isEmpty()) EMPTY_NAME_SENTINEL else trimmed
        )
        refresh()
    }

    fun setAlwaysAddress(enabled: Boolean) {
        secretStore.writeSecret(SLOT_ALWAYS_ADDRESS, enabled.toString())
        refresh()
    }

    private fun read(): PersonalizationSettings {
        val storedName = secretStore.readSecret(SLOT_PREFERRED_NAME)
        val preferredName = when (storedName) {
            null -> PersonalizationDefaults.PREFERRED_NAME
            EMPTY_NAME_SENTINEL -> ""
            else -> storedName
        }
        val alwaysAddress = secretStore.readSecret(SLOT_ALWAYS_ADDRESS)
            ?.toBooleanStrictOrNull() ?: true
        return PersonalizationSettings(preferredName, alwaysAddress)
    }

    private fun refresh() {
        _settings.value = read()
    }

    companion object {
        private const val SLOT_PREFERRED_NAME = "personalization_preferred_name"
        private const val SLOT_ALWAYS_ADDRESS = "personalization_always_address"
        private const val EMPTY_NAME_SENTINEL = "jarvis.personalization.name.empty"
    }
}
