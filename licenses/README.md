# Android Native audio dependencies

The Kotlin layer and the native bridge are distributed under the repository's [GPLv3 license](../LICENSE).

* [FFmpeg 7.1.6](https://ffmpeg.org/releases/ffmpeg-7.1.6.tar.xz) is built from unmodified sources. FFmpeg is copyright the FFmpeg developers and available under [LGPL v2.1 or later](FFmpeg-LGPL-2.1.txt). This build statically links libavformat, libavcodec, libavutil and libswresample. Neither GPL-only components nor nonfree components of FFmpeg are enabled.
* [SILK SDK](https://github.com/kn007/silk-v3-decoder/tree/507be6bca8ce1fb977a061481f1d79e8c610e309/silk) is copyright 2006–2012 Skype Limited. See the [SDK notice](SILK.txt) and [repository license](silk-v3-decoder-MIT.txt). Only the portable C sources are compiled.
* The Android Native sources JAR includes the FFmpeg source archive, the SILK SDK sources used in this build, license notices and the build recipe. The Git source tag contains the Gradle wrapper. See the SHA-256 values in the root build script and the configure flags in `src/androidNativeArm64Main/c/build.sh`.
* When distributing a linked executable, retain these notices and provide the corresponding sources and build instructions in accordance with the applicable licenses.
