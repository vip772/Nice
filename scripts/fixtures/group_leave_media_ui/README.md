# Favorite media UI lifecycle fixture

Run `python3 scripts/check_group_leave_media_ui.py` from the repository. This is a focused check of the actual `GroupLeaveFavoriteMedia.kt` source, not a second implementation of its loader.

The first phase compiles the entire production Kotlin file with SDK 37, the Compose compiler plugin, the actual `SharedTasks`, `TaskOwner`, `ResourceBudget`, and favorites protocol. Only `SettingsModel` and `ReceiverTransport` are explicit transport doubles in that phase.

The second phase compiles the checks as a friend module. JVM platform doubles replace Handler/Looper, Bundle/ResultReceiver/PFD, bitmap/retriever/player boundaries, and the minimal native View hierarchy. The private production video View is instantiated reflectively; its release and pin logic is not copied into the tests. Compose pixels are not rendered.

The checks cover:

- Twenty 320×320×4 thumbnail reservations within 8 MiB, rejection of a twenty-first, and the independent 16 MiB preview partition.
- One 16 MiB image preview or two 8 MiB video previews, returned capacity, and thumbnail/retriever cleanup on success or failure.
- Exact media request shape and response status/version/account/id/type matching; duplicate and late result FDs are closed.
- Cancellation of queued main-thread publication, including a cleanup exception that must not prevent request removal.
- Twenty-four admitted requests, refusal of a twenty-fifth, queued cancellation, and a codec that deliberately ignores interruption.
- Pin retention past loader closure, actual production video View release failures, factory cleanup retry, and replacement only after old retained resources are released.

A latch enqueued directly on the same single executor establishes that earlier tasks, `OwnedTask.run` cleanup, and `afterExit` have actually returned. Checks use no sleeps or polling. The manually drained main Handler queue makes pending publication observable.

The injected PFD close exception tests the code's conservative cleanup contract. It is not evidence that an Android `ParcelFileDescriptor.close()` exception leaves an OS descriptor open. Bitmap sizes and codec outcomes are controlled data; reservation weights are not measurements or promises of Android heap, graphics, or codec memory use. Binder/native decode/player behavior, Compose rendering/touch, ART/R8, and device performance remain outside this JVM fixture.

Dependencies are explicit local diagnostic inputs: SDK 37 at `/tmp/nice-android37-sdk/android.jar`, Kotlin 2.4.0 and Compose compiler at `/tmp/pl-kotlin-libs`, and the already installed Compose class jars under the Gradle transform cache. `NICE_ANDROID_JAR` and `NICE_KOTLIN_LIBS` can select alternate equivalent inputs. The script does not download dependencies, run Gradle, or build an APK. Production and Kotlin fixture source hashes must remain unchanged over the run.
