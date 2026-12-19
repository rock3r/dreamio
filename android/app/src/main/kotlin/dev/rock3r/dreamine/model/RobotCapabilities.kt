package dev.rock3r.dreamine.model

import androidx.compose.runtime.Immutable

@Immutable
data class RobotCapabilities(
    val deviceName: String? = null,
    val firmwareLabel: String? = null,
    val suctionOptions: List<String> = emptyList(),
    val cleaningModeOptions: List<String> = emptyList(),
    val humidityOptions: List<String> = emptyList(),
    val routeOptions: List<String> = emptyList(),
    val carpetCleaningOptions: List<String> = emptyList(),
    val dryingTimeOptions: List<String> = emptyList(),
    val autoEmptyModeOptions: List<String> = emptyList(),
    val mopWashLevelOptions: List<String> = emptyList(),
    val selfCleanAreaRange: IntRange? = null,
    val supportsWaterTemperature: Boolean = false,
    val supportsSilentDry: Boolean = false,
    val supportsDetergentMix: Boolean = false,
    val supportsStationMode: Boolean = false,
    val supportsMopWashFrequency: Boolean = false,
    val supportsCleanWaterTankStatus: Boolean = false,
    val supportsDirtyWaterTankStatus: Boolean = false,
    val supportsDustBagStatus: Boolean = false,
    val supportsDetergentStatus: Boolean = false,
    val supportsWaterTankDrain: Boolean = false,
    val supportsDndTimes: Boolean = false,
    val consumableKeys: Set<String> = emptySet(),
    val hasCleaningHistory: Boolean = false,
    val demo: Boolean = false,
) {
    fun supportsRoute(order: CleanOrder): Boolean = when (order) {
        CleanOrder.ByRoom -> "standard" in routeOptions
        CleanOrder.Efficient -> "quick" in routeOptions
        CleanOrder.EdgeFirst -> "intensive" in routeOptions || "deep" in routeOptions
    }

    fun routeOption(order: CleanOrder): String? = when (order) {
        CleanOrder.ByRoom -> "standard".takeIf { it in routeOptions }
        CleanOrder.Efficient -> "quick".takeIf { it in routeOptions }
        CleanOrder.EdgeFirst -> listOf("intensive", "deep").firstOrNull { it in routeOptions }
    }

    companion object {
        /** Today's Demo UI options (unchanged). */
        val Demo = RobotCapabilities(
            deviceName = "X50 Ultra Complete",
            firmwareLabel = "1.0.0",
            suctionOptions = listOf("quiet", "standard", "strong", "turbo"),
            cleaningModeOptions = listOf("sweeping", "mopping", "sweeping_and_mopping", "mopping_after_sweeping"),
            humidityOptions = listOf("slightly_dry", "moist", "wet"),
            routeOptions = listOf("standard", "intensive", "quick"),
            carpetCleaningOptions = listOf("avoidance", "adaptation", "remove_mop", "ignore", "cross"),
            dryingTimeOptions = listOf("2h", "3h", "4h"),
            autoEmptyModeOptions = listOf("off", "standard", "high_frequency", "low_frequency"),
            mopWashLevelOptions = emptyList(),
            selfCleanAreaRange = null,
            supportsWaterTemperature = true,
            supportsSilentDry = true,
            supportsDetergentMix = true,
            supportsStationMode = true,
            supportsMopWashFrequency = true,
            supportsCleanWaterTankStatus = true,
            supportsDirtyWaterTankStatus = true,
            supportsDustBagStatus = true,
            supportsDetergentStatus = true,
            supportsWaterTankDrain = true,
            supportsDndTimes = true,
            consumableKeys = setOf(
                "main_brush",
                "side_brush",
                "filter",
                "sensor",
                "mop_pad",
                "detergent",
                "silver_ion",
            ),
            hasCleaningHistory = true,
            demo = true,
        )

        fun carpetPolicyLabel(canonical: String): String = when (canonical.trim().lowercase()) {
            "avoidance" -> "Avoidance"
            "adaptation" -> "Adaptation"
            "remove_mop" -> "Remove mop"
            "vacuum_and_mop" -> "Vacuum and mop"
            "ignore" -> "Ignore"
            "cross" -> "Cross"
            else -> canonical.trim().replace('_', ' ').replaceFirstChar { it.uppercase() }
        }

        fun mopWashLevelLabel(canonical: String): String = when (canonical.trim().lowercase()) {
            "deep" -> "Deep"
            "daily" -> "Daily"
            "water_saving" -> "Water saving"
            else -> canonical.trim().replace('_', ' ').replaceFirstChar { it.uppercase() }
        }

        fun autoEmptyModeLabel(canonical: String): String = when (canonical.trim().lowercase()) {
            "off" -> "Off"
            "standard" -> "Standard"
            "high_frequency" -> "High frequency"
            "low_frequency" -> "Low frequency"
            else -> canonical.trim().replace('_', ' ').replaceFirstChar { it.uppercase() }
        }
    }
}
