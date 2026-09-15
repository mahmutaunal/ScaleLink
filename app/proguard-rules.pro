# =============================================================================
# ScaleLink - R8 / ProGuard rules
# AlpWare Studio
# =============================================================================
#
# Keep this configuration intentionally small.
#
# AndroidX, Jetpack Compose, Room, Health Connect, DataStore, Coroutines and
# other modern Android libraries ship the consumer rules they require.
# Broad -keep rules would reduce R8's ability to optimize and shrink the app.
#
# Add new rules only when a dependency relies on reflection, JNI or runtime
# class-name lookup and does not provide adequate consumer rules itself.
# =============================================================================


# -----------------------------------------------------------------------------
# Application model
# -----------------------------------------------------------------------------
#
# ScaleLink currently does not rely on reflection-based serialization for its
# domain models. Therefore ScaleDevice, ScaleMeasurement and related models
# should remain eligible for shrinking and obfuscation.
#
# Do NOT add broad rules such as:
#
# -keep class com.alpwarestudio.scalelink.** { *; }
#
# Doing so would effectively disable most benefits of R8 for application code.


# -----------------------------------------------------------------------------
# Bluetooth / Scale drivers
# -----------------------------------------------------------------------------
#
# Scale drivers are registered through normal Kotlin references rather than
# reflection or dynamic class-name loading. No keep rule is required.
#
# If a future driver/plugin architecture loads implementations using reflection,
# add a dedicated annotation and keep only annotated driver implementations.


# -----------------------------------------------------------------------------
# Jetpack Compose
# -----------------------------------------------------------------------------
#
# Compose supports R8 and does not require application-wide keep rules.
# Required rules are supplied by the relevant AndroidX dependencies.


# -----------------------------------------------------------------------------
# Kotlin Coroutines / Flow
# -----------------------------------------------------------------------------
#
# kotlinx.coroutines does not require ScaleLink-specific keep rules.
# Do not keep coroutine implementation classes.


# -----------------------------------------------------------------------------
# Health Connect
# -----------------------------------------------------------------------------
#
# AndroidX Health Connect supplies its required consumer configuration.
# ScaleLink's record mapping uses typed APIs and does not require reflection.


# -----------------------------------------------------------------------------
# Room
# -----------------------------------------------------------------------------
#
# Room generates the database implementation at compile time and supplies
# appropriate consumer rules. Do not keep all entities or DAO classes unless
# a future dependency accesses them reflectively.


# -----------------------------------------------------------------------------
# DataStore
# -----------------------------------------------------------------------------
#
# Preferences DataStore requires no ScaleLink-specific R8 configuration.


# -----------------------------------------------------------------------------
# Android components
# -----------------------------------------------------------------------------
#
# Activities, services and other manifest components are automatically handled
# by the Android build tools/R8. Broad component keep rules are unnecessary.


# -----------------------------------------------------------------------------
# Native methods
# -----------------------------------------------------------------------------
#
# ScaleLink currently contains no JNI/native integration.
#
# Keep this example for future native dependencies:
#
# -keepclasseswithmembernames,includedescriptorclasses class * {
#     native <methods>;
# }


# -----------------------------------------------------------------------------
# Generic signatures and annotations
# -----------------------------------------------------------------------------
#
# Retain metadata commonly useful for libraries, debugging and future
# reflection-based integrations without keeping application classes themselves.

-keepattributes Signature
-keepattributes RuntimeVisibleAnnotations
-keepattributes RuntimeInvisibleAnnotations
-keepattributes AnnotationDefault
-keepattributes InnerClasses
-keepattributes EnclosingMethod


# -----------------------------------------------------------------------------
# Source information
# -----------------------------------------------------------------------------
#
# Keep source file information for more useful de-obfuscated crash reports.
# Line numbers are also valuable when mapping release stack traces.

-keepattributes SourceFile,LineNumberTable


# -----------------------------------------------------------------------------
# Kotlin metadata
# -----------------------------------------------------------------------------
#
# Kotlin metadata should normally be handled correctly by R8. Do not keep every
# Kotlin class simply to preserve metadata.


# -----------------------------------------------------------------------------
# Debug logging
# -----------------------------------------------------------------------------
#
# Do not globally remove Log calls here yet.
#
# During ScaleLink's early releases, BLE/GATT diagnostics can be important for
# investigating device-specific issues. Logging policy should instead ensure
# that no sensitive health measurements or Bluetooth identifiers are emitted
# in production logs.
#
# Once the driver ecosystem is stable, release-only log stripping can be
# considered separately.


# -----------------------------------------------------------------------------
# Warnings
# -----------------------------------------------------------------------------
#
# Avoid global:
#
# -dontwarn **
#
# Missing-class warnings often expose real dependency/configuration problems.
# Suppress only a specific known-safe library warning when one actually occurs.


# =============================================================================
# End of ScaleLink R8 configuration
# =============================================================================
