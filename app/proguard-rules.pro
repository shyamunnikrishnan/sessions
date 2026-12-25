# R8 rules for the release build. The libraries used (Room, Glance, Compose, DataStore, Coil,
# OkHttp) ship their own keep rules, and the app uses no reflection.

# Glance remembers by class name which receiver belongs to which widget. R8 must not merge the four
# widget classes into one or give them new names from one release to the next.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget { <init>(); }
