# R8 rules for release builds. Most libraries ship their own consumer rules; add here only what a
# device shows is missing.

# PdfBox-Android (Phase 8.11) can use JP2ForAndroid for JPEG 2000 pictures when it's there; Forkbook leaves it out,
# and such a picture is drawn from the page instead.
-dontwarn com.gemalto.jp2.JP2Decoder
