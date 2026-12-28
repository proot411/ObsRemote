# Project-specific R8 rules.
#
# Compose, kotlinx-serialization, Glance and Material ship their own consumer
# rules in their AARs, so almost nothing is needed here. Add keeps only for
# code reached through reflection that is not covered by those.

# kotlinx-serialization: generated serializers are referenced directly from
# Protocol.kt (reified inline), no reflection lookup by name is used.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# Keep line numbers for readable crash reports.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
