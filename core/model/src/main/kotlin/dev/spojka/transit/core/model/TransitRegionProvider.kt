package dev.spojka.transit.core.model

/**
 * Declarative provider contract for a transit region.
 * UI and domain layers depend ONLY on this interface and RegionRegistry — never on city-name branches.
 */
interface TransitRegionProvider {
    val definition: RegionDefinition

    val id: String
        get() = definition.id

    val isEnabled: Boolean
        get() = definition.enabled

    fun supports(capability: RegionCapability): Boolean =
        capability in definition.capabilities
}
