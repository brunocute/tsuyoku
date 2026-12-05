# Third-party licences

Tsuyoku is built with the open source and Google libraries, data and assets below. Each library's licence was read from its own published Maven POM (the file its maintainers ship with it), for the exact version this app uses. Map, model and font terms were read from their own websites. The same text is in the app under Settings > Licences.

## This app

Tsuyoku's own code: Copyright (C) 2026 Arya Kakani, GNU General Public License v3.0 (https://www.gnu.org/licenses/gpl-3.0.html), with a draft section 7 permission for the proprietary Google libraries below. Not everything here is open source: ML Kit, Google Play services, Firebase, Play Core and Play Integrity are proprietary. The Tsuyoku name, the Tsuyo character and the logo are not covered by the GPL.

## Not code

- **AI models** (optional, downloaded only when you tap Download, never bundled in the app): **Gemma 4 E2B** by Google, Apache License 2.0, from https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm ; **Qwen3 0.6B** (int4, thinking off) by the Qwen team at Alibaba, Apache License 2.0, converted for LiteRT-LM by litert-community, from https://huggingface.co/litert-community/Qwen3-0.6B-int4 . Each download is checked against its published SHA-256 before use.
- **Map data**: © OpenStreetMap contributors, available under the Open Database License (ODbL), https://www.openstreetmap.org/copyright. Tiles and styles from OpenFreeMap (https://openfreemap.org, no key, MIT-licensed project) using the OpenMapTiles schema (© OpenMapTiles). Credited on the live map (MapLibre's attribution button) and on the finish animation.
- **Space Grotesk** font: Copyright 2020 The Space Grotesk Project Authors (https://github.com/floriankarsten/space-grotesk), SIL Open Font License 1.1. Full text at the end of Settings > Licences (app/src/main/assets/licenses/SpaceGrotesk-OFL.txt).
- **Inter** font: Copyright 2016 The Inter Project Authors (https://github.com/rsms/inter), SIL Open Font License 1.1. Full text at the end of Settings > Licences (app/src/main/assets/licenses/Inter-OFL.txt).
- **Weather**: data from WeatherAPI.com, credited on Today ("Weather by WeatherAPI.com").
- **Pose models**: part of ML Kit Pose Detection (ML Kit Terms of Service, below).

## Libraries

### Apache License 2.0

https://www.apache.org/licenses/LICENSE-2.0

- androidx.activity:activity-compose:1.9.3
- androidx.activity:activity-ktx:1.9.3
- androidx.activity:activity:1.9.3
- androidx.annotation:annotation-experimental:1.4.1
- androidx.annotation:annotation-jvm:1.9.1
- androidx.annotation:annotation:1.9.1
- androidx.appcompat:appcompat-resources:1.6.1
- androidx.appcompat:appcompat:1.6.1
- androidx.arch.core:core-common:2.2.0
- androidx.arch.core:core-runtime:2.2.0
- androidx.autofill:autofill:1.0.0
- androidx.biometric:biometric:1.1.0
- androidx.browser:browser:1.4.0
- androidx.camera:camera-camera2:1.4.1
- androidx.camera:camera-lifecycle:1.4.1
- androidx.camera:camera-video:1.4.1
- androidx.camera:camera-view:1.4.1
- androidx.collection:collection-jvm:1.4.4
- androidx.collection:collection-ktx:1.4.4
- androidx.collection:collection:1.4.4
- androidx.compose.animation:animation-android:1.7.6
- androidx.compose.animation:animation-core-android:1.7.6
- androidx.compose.animation:animation-core:1.7.6
- androidx.compose.animation:animation:1.7.6
- androidx.compose.foundation:foundation-android:1.7.6
- androidx.compose.foundation:foundation-layout-android:1.7.6
- androidx.compose.foundation:foundation-layout:1.7.6
- androidx.compose.foundation:foundation:1.7.6
- androidx.compose.material3:material3-android:1.3.1
- androidx.compose.material3:material3:1.3.1
- androidx.compose.material:material-icons-core-android:1.7.6
- androidx.compose.material:material-icons-core:1.7.6
- androidx.compose.material:material-ripple-android:1.7.6
- androidx.compose.material:material-ripple:1.7.6
- androidx.compose.runtime:runtime-android:1.7.6
- androidx.compose.runtime:runtime-saveable-android:1.7.6
- androidx.compose.runtime:runtime-saveable:1.7.6
- androidx.compose.runtime:runtime:1.7.6
- androidx.compose.ui:ui-android:1.7.6
- androidx.compose.ui:ui-geometry-android:1.7.6
- androidx.compose.ui:ui-geometry:1.7.6
- androidx.compose.ui:ui-graphics-android:1.7.6
- androidx.compose.ui:ui-graphics:1.7.6
- androidx.compose.ui:ui-text-android:1.7.6
- androidx.compose.ui:ui-text:1.7.6
- androidx.compose.ui:ui-tooling-preview-android:1.7.6
- androidx.compose.ui:ui-tooling-preview:1.7.6
- androidx.compose.ui:ui-unit-android:1.7.6
- androidx.compose.ui:ui-unit:1.7.6
- androidx.compose.ui:ui-util-android:1.7.6
- androidx.compose.ui:ui-util:1.7.6
- androidx.compose.ui:ui:1.7.6
- androidx.concurrent:concurrent-futures-ktx:1.2.0
- androidx.concurrent:concurrent-futures:1.2.0
- androidx.core:core-ktx:1.15.0
- androidx.core:core-remoteviews:1.1.0
- androidx.core:core:1.15.0
- androidx.credentials:credentials-play-services-auth:1.5.0
- androidx.credentials:credentials:1.5.0
- androidx.cursoradapter:cursoradapter:1.0.0
- androidx.customview:customview-poolingcontainer:1.0.0
- androidx.customview:customview:1.0.0
- androidx.datastore:datastore-core:1.0.0
- androidx.datastore:datastore-preferences-core:1.0.0
- androidx.datastore:datastore-preferences:1.0.0
- androidx.datastore:datastore:1.0.0
- androidx.drawerlayout:drawerlayout:1.0.0
- androidx.emoji2:emoji2-views-helper:1.3.0
- androidx.emoji2:emoji2:1.3.0
- androidx.exifinterface:exifinterface:1.3.2
- androidx.fragment:fragment:1.8.2
- androidx.glance:glance-appwidget-proto:1.1.1
- androidx.glance:glance-appwidget:1.1.1
- androidx.glance:glance:1.1.1
- androidx.graphics:graphics-path:1.0.1
- androidx.health.connect:connect-client-proto:1.1.0
- androidx.health.connect:connect-client:1.1.0
- androidx.interpolator:interpolator:1.0.0
- androidx.lifecycle:lifecycle-common-java8:2.8.7
- androidx.lifecycle:lifecycle-common-jvm:2.8.7
- androidx.lifecycle:lifecycle-common:2.8.7
- androidx.lifecycle:lifecycle-livedata-core-ktx:2.8.7
- androidx.lifecycle:lifecycle-livedata-core:2.8.7
- androidx.lifecycle:lifecycle-livedata:2.8.7
- androidx.lifecycle:lifecycle-process:2.8.7
- androidx.lifecycle:lifecycle-runtime-android:2.8.7
- androidx.lifecycle:lifecycle-runtime-compose-android:2.8.7
- androidx.lifecycle:lifecycle-runtime-compose:2.8.7
- androidx.lifecycle:lifecycle-runtime-ktx-android:2.8.7
- androidx.lifecycle:lifecycle-runtime-ktx:2.8.7
- androidx.lifecycle:lifecycle-runtime:2.8.7
- androidx.lifecycle:lifecycle-service:2.8.7
- androidx.lifecycle:lifecycle-viewmodel-android:2.8.7
- androidx.lifecycle:lifecycle-viewmodel-compose-android:2.8.7
- androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7
- androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7
- androidx.lifecycle:lifecycle-viewmodel-savedstate:2.8.7
- androidx.lifecycle:lifecycle-viewmodel:2.8.7
- androidx.loader:loader:1.0.0
- androidx.localbroadcastmanager:localbroadcastmanager:1.0.0
- androidx.navigation:navigation-common-ktx:2.8.5
- androidx.navigation:navigation-common:2.8.5
- androidx.navigation:navigation-compose:2.8.5
- androidx.navigation:navigation-runtime-ktx:2.8.5
- androidx.navigation:navigation-runtime:2.8.5
- androidx.profileinstaller:profileinstaller:1.4.1
- androidx.resourceinspection:resourceinspection-annotation:1.0.1
- androidx.room:room-common-jvm:2.7.0
- androidx.room:room-common:2.7.0
- androidx.room:room-runtime-android:2.7.0
- androidx.room:room-runtime:2.7.0
- androidx.savedstate:savedstate-ktx:1.2.1
- androidx.savedstate:savedstate:1.2.1
- androidx.sqlite:sqlite-android:2.5.0
- androidx.sqlite:sqlite-framework-android:2.5.0
- androidx.sqlite:sqlite-framework:2.5.0
- androidx.sqlite:sqlite:2.5.0
- androidx.startup:startup-runtime:1.1.1
- androidx.tracing:tracing-ktx:1.2.0
- androidx.tracing:tracing:1.2.0
- androidx.vectordrawable:vectordrawable-animated:1.1.0
- androidx.vectordrawable:vectordrawable:1.1.0
- androidx.versionedparcelable:versionedparcelable:1.1.1
- androidx.viewpager:viewpager:1.0.0
- androidx.work:work-multiprocess:2.11.2
- androidx.work:work-runtime-ktx:2.11.2
- androidx.work:work-runtime:2.11.2
- com.google.ai.edge.litertlm:litertlm-android:0.19.1
- com.google.android.datatransport:transport-api:2.2.1
- com.google.android.datatransport:transport-backend-cct:2.3.3
- com.google.android.datatransport:transport-runtime:2.2.6
- com.google.android:annotations:4.1.1.4
- com.google.auto.value:auto-value-annotations:1.6.3
- com.google.code.findbugs:jsr305:3.0.2
- com.google.code.gson:gson:2.14.0
- com.google.errorprone:error_prone_annotations:2.48.0
- com.google.firebase:firebase-annotations:16.2.0
- com.google.firebase:firebase-appcheck-interop:17.0.0
- com.google.firebase:firebase-common-ktx:21.0.0
- com.google.firebase:firebase-common:21.0.0
- com.google.firebase:firebase-components:18.0.0
- com.google.firebase:firebase-database-collection:18.0.1
- com.google.firebase:firebase-encoders-json:17.1.0
- com.google.firebase:firebase-encoders:17.0.0
- com.google.firebase:firebase-firestore:25.1.4
- com.google.firebase:protolite-well-known-types:18.0.1
- com.google.guava:failureaccess:1.0.1
- com.google.guava:guava:32.1.3-android
- com.jakewharton.timber:timber:5.0.1
- com.squareup.okhttp3:okhttp:4.12.0
- com.squareup.okio:okio-jvm:3.6.0
- com.squareup.okio:okio:3.6.0
- io.grpc:grpc-android:1.62.2
- io.grpc:grpc-api:1.62.2
- io.grpc:grpc-context:1.62.2
- io.grpc:grpc-core:1.62.2
- io.grpc:grpc-okhttp:1.62.2
- io.grpc:grpc-protobuf-lite:1.62.2
- io.grpc:grpc-stub:1.62.2
- io.grpc:grpc-util:1.62.2
- io.perfmark:perfmark-api:0.26.0
- javax.inject:javax.inject:1
- org.jetbrains.kotlin:kotlin-reflect:2.4.0
- org.jetbrains.kotlin:kotlin-stdlib-common:2.4.0
- org.jetbrains.kotlin:kotlin-stdlib-jdk7:1.9.10
- org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.9.10
- org.jetbrains.kotlin:kotlin-stdlib:2.4.0
- org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0
- org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.11.0
- org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0
- org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.11.0
- org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0
- org.jetbrains.kotlinx:kotlinx-serialization-core-jvm:1.7.3
- org.jetbrains.kotlinx:kotlinx-serialization-core:1.7.3
- org.jetbrains.kotlinx:kotlinx-serialization-json-jvm:1.7.3
- org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3
- org.jetbrains:annotations:23.0.0
- org.jspecify:jspecify:1.0.0
- org.maplibre.gl:android-sdk-geojson:6.0.1
- org.maplibre.gl:android-sdk-turf:6.0.1

### Android Software Development Kit License

https://developer.android.com/studio/terms.html

- com.google.android.gms:play-services-auth-api-phone:18.0.2
- com.google.android.gms:play-services-auth-base:18.0.10
- com.google.android.gms:play-services-auth-blockstore:16.4.0
- com.google.android.gms:play-services-auth:21.1.1
- com.google.android.gms:play-services-base:18.5.0
- com.google.android.gms:play-services-basement:18.4.0
- com.google.android.gms:play-services-fido:21.0.0
- com.google.android.gms:play-services-identity-credentials:16.0.0-alpha02
- com.google.android.gms:play-services-location:21.3.0
- com.google.android.gms:play-services-tasks:18.2.0
- com.google.android.libraries.identity.googleid:googleid:1.1.1
- com.google.android.odml:image:1.0.0-beta1
- com.google.android.recaptcha:recaptcha:18.6.1
- com.google.firebase:firebase-auth-interop:20.0.0
- com.google.firebase:firebase-auth:23.2.1

### ML Kit Terms of Service

https://developers.google.com/ml-kit/terms

- com.google.mlkit:acceleration:16.0.0-beta2
- com.google.mlkit:common:18.11.0
- com.google.mlkit:mediapipe-internal:17.0.0-beta10
- com.google.mlkit:pose-detection-accurate:18.0.0-beta5
- com.google.mlkit:pose-detection-common:18.0.0-beta5
- com.google.mlkit:pose-detection:18.0.0-beta5
- com.google.mlkit:vision-common:17.3.0
- com.google.mlkit:vision-interfaces:16.3.0

### BSD 3-Clause License

https://opensource.org/licenses/BSD-3-Clause

- androidx.glance:glance-appwidget-external-protobuf:1.1.1
- androidx.health.connect:connect-client-external-protobuf:1.1.0
- com.google.protobuf:protobuf-javalite:3.25.5

### BSD 2-Clause License

https://opensource.org/licenses/BSD-2-Clause

- org.maplibre.gl:android-sdk:11.13.5
- org.maplibre.gl:maplibre-android-gestures:0.0.4

### MIT License

https://opensource.org/licenses/MIT

- org.checkerframework:checker-qual:3.37.0
- org.codehaus.mojo:animal-sniffer-annotations:1.23

### Apache License 2.0, and BSD (libyuv, bundled)

https://www.apache.org/licenses/LICENSE-2.0 and https://chromium.googlesource.com/libyuv/libyuv/+/refs/heads/main/LICENSE

- androidx.camera:camera-core:1.4.1

### Play Core Software Development Kit Terms of Service

https://developer.android.com/guide/playcore/license

- com.google.android.play:core-common:2.0.3

### Play Integrity API Terms of Service

https://developer.android.com/google/play/integrity/overview#tos

- com.google.android.play:integrity:1.3.0
