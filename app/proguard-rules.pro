# WorkManager (the hourly sample) opens its Room database by reflection on the generated class's
# no-argument constructor, which R8 otherwise removes: the release build crashed on launch.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
