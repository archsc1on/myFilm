# CloudStream plugins extend engine classes by name at runtime, so R8 must not
# rename or strip the module's public plugin API once it is added in Step 3.
-keep class com.animex.cloud.core.cloudstream.** { *; }
