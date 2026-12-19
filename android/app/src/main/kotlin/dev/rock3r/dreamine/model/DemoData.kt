package dev.rock3r.dreamine.model

object DemoData {
    private fun rect(left: Float, top: Float, right: Float, bottom: Float) = listOf(
        MapPoint(left, top), MapPoint(right, top), MapPoint(right, bottom), MapPoint(left, bottom),
    )

    val groundFloor = SavedMap(
        id = 1,
        name = "Ground floor",
        floorName = "Floor 1",
        rooms = listOf(
            Room(1, "Living Room", RoomKind.LivingRoom, rect(0.08f, 0.10f, 0.50f, 0.48f), 24.6f, "Wood", 1),
            Room(2, "Kitchen", RoomKind.Kitchen, rect(0.53f, 0.10f, 0.92f, 0.36f), 15.8f, "Tile", 2),
            Room(3, "Dining", RoomKind.Dining, rect(0.53f, 0.39f, 0.92f, 0.58f), 11.2f, "Wood", 3),
            Room(4, "Bedroom", RoomKind.Bedroom, rect(0.08f, 0.51f, 0.36f, 0.88f), 19.4f, "Wood", 4),
            Room(5, "Bathroom", RoomKind.Bathroom, rect(0.39f, 0.61f, 0.62f, 0.88f), 8.7f, "Tile", 5),
            Room(6, "Office", RoomKind.Office, rect(0.65f, 0.61f, 0.92f, 0.88f), 10.5f, "Wood", 6),
            Room(7, "Hallway", RoomKind.Hallway, rect(0.39f, 0.51f, 0.50f, 0.58f), 4.2f, "Tile", 7),
        ),
        noGoZones = listOf(NoGoZone(1, MapRect(0.515f, 0.12f, 0.545f, 0.34f), "Kitchen threshold")),
        noMopZones = listOf(NoMopZone(1, MapRect(0.14f, 0.54f, 0.34f, 0.84f), "Bedroom rug")),
        walls = listOf(
            WallSegment(1, MapPoint(0.53f, 0.38f), MapPoint(0.92f, 0.38f)),
            WallSegment(2, MapPoint(0.38f, 0.61f), MapPoint(0.38f, 0.88f)),
        ),
        carpets = listOf(CarpetZone(1, MapRect(0.18f, 0.27f, 0.38f, 0.42f), "Living room rug")),
        furniture = listOf(
            FurnitureItem(1, MapPoint(0.20f, 0.20f), FurnitureKind.Sofa, "Sofa"),
            FurnitureItem(2, MapPoint(0.37f, 0.24f), FurnitureKind.Tv, "TV"),
            FurnitureItem(3, MapPoint(0.72f, 0.22f), FurnitureKind.Cabinet, "Island"),
            FurnitureItem(4, MapPoint(0.67f, 0.47f), FurnitureKind.Table, "Table"),
            FurnitureItem(5, MapPoint(0.16f, 0.68f), FurnitureKind.Bed, "Bed"),
            FurnitureItem(6, MapPoint(0.78f, 0.72f), FurnitureKind.Desk, "Desk"),
            FurnitureItem(7, MapPoint(0.44f, 0.76f), FurnitureKind.Plant, "Plant"),
        ),
        robotPosition = MapPoint(0.38f, 0.33f),
        robotHeadingDeg = -28f,
        path = listOf(
            MapPoint(0.30f, 0.44f), MapPoint(0.34f, 0.39f), MapPoint(0.38f, 0.33f),
            MapPoint(0.44f, 0.38f), MapPoint(0.48f, 0.44f), MapPoint(0.49f, 0.55f),
        ),
        dockPosition = MapPoint(0.32f, 0.455f),
        updatedLabel = "Edited today",
    )

    val upperFloor = SavedMap(
        id = 2,
        name = "Upper floor",
        floorName = "Floor 2",
        rooms = listOf(
            Room(11, "Loft", RoomKind.Loft, rect(0.10f, 0.12f, 0.56f, 0.48f), 22.1f, "Wood", 1),
            Room(12, "Guest room", RoomKind.Bedroom, rect(0.59f, 0.12f, 0.90f, 0.44f), 16.4f, "Wood", 2),
            Room(13, "Studio", RoomKind.Studio, rect(0.10f, 0.52f, 0.48f, 0.86f), 17.8f, "Wood", 3),
            Room(14, "Bathroom", RoomKind.Bathroom, rect(0.51f, 0.52f, 0.90f, 0.86f), 12.3f, "Tile", 4),
        ),
        noGoZones = emptyList(),
        walls = listOf(WallSegment(11, MapPoint(0.56f, 0.44f), MapPoint(0.90f, 0.44f))),
        carpets = listOf(CarpetZone(11, MapRect(0.18f, 0.24f, 0.36f, 0.38f), "Loft rug")),
        furniture = listOf(
            FurnitureItem(11, MapPoint(0.24f, 0.22f), FurnitureKind.Sofa, "Lounge"),
            FurnitureItem(12, MapPoint(0.72f, 0.26f), FurnitureKind.Bed, "Guest bed"),
            FurnitureItem(13, MapPoint(0.27f, 0.66f), FurnitureKind.Desk, "Studio desk"),
        ),
        robotPosition = MapPoint(0.26f, 0.58f),
        robotHeadingDeg = 35f,
        path = listOf(MapPoint(0.30f, 0.80f), MapPoint(0.26f, 0.70f), MapPoint(0.26f, 0.58f)),
        dockPosition = MapPoint(0.30f, 0.84f),
        updatedLabel = "Edited yesterday",
    )

    val consumables = listOf(
        Consumable(1, "Main brush", 78, "~ 156 h left", ConsumableKind.MainBrush),
        Consumable(2, "Side brush", 64, "~ 128 h left", ConsumableKind.SideBrush),
        Consumable(3, "Filter", 42, "~ 84 h left", ConsumableKind.Filter),
        Consumable(4, "Sensors", 88, "Wipe sensors · inspect regularly", ConsumableKind.Sensor),
        Consumable(5, "Mop pads", 57, "~ 114 h left", ConsumableKind.MopPad),
        Consumable(6, "Dust bag", 33, "33% remaining · replace soon", ConsumableKind.DustBag),
        Consumable(7, "Detergent", 71, "~ 213 washes left", ConsumableKind.Detergent),
        Consumable(8, "Silver ion module", 49, "Replace when 0%", ConsumableKind.SilverIon),
    )

    val schedules = listOf(
        ScheduleItem(1, "08:30", "Mon–Fri", "Entire floor · Vacuum & mop", true),
        ScheduleItem(2, "13:00", "Sat, Sun", "Living room + Kitchen · Vacuum", true),
        ScheduleItem(3, "22:30", "Daily", "Dock wash & dry only", false),
    )

    val history = listOf(
        CleaningHistoryEntry(1, "Today, 09:12", 78.4f, 41, "Vacuum & mop · Entire floor"),
        CleaningHistoryEntry(2, "Yesterday, 18:04", 34.2f, 19, "Vacuum · Living Room + Kitchen"),
        CleaningHistoryEntry(3, "Yesterday, 08:30", 86.0f, 47, "Vacuum & mop · Entire floor"),
        CleaningHistoryEntry(4, "16 Dec, 13:00", 42.8f, 24, "Mop · Living Room + Kitchen"),
        CleaningHistoryEntry(5, "15 Dec, 08:31", 86.0f, 46, "Vacuum, then mop · Entire floor"),
    )

    val wifiSamples = listOf(
        WifiSample(0.16f, 0.70f, 0.82f), WifiSample(0.32f, 0.62f, 0.91f), WifiSample(0.48f, 0.56f, 0.78f),
        WifiSample(0.64f, 0.50f, 0.62f), WifiSample(0.80f, 0.46f, 0.44f), WifiSample(0.36f, 0.80f, 0.96f),
        WifiSample(0.58f, 0.72f, 0.86f), WifiSample(0.74f, 0.64f, 0.55f), WifiSample(0.50f, 0.84f, 0.72f),
    )

    val savedWifi = listOf(
        WifiNetwork("Home Wi-Fi", -48, "5 GHz", channel = "36", connected = true),
        WifiNetwork("Home Wi-Fi 2.4", -56, "2.4 GHz", channel = "6"),
        WifiNetwork("Guest Wi-Fi", -71, "2.4 GHz", channel = "11"),
        WifiNetwork("Studio 5G", -80, "5 GHz", channel = "44"),
    )
}
