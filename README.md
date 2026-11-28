# School

An Android TV app for browsing and watching [Stabrise School](https://school.stabrise.com/) video lessons with a TV remote. 

## Features

- Home page with a row of videos for each subject, starting with the subject's icon and name
- Subject pages with a row of videos for each topic; rows load more as you scroll
- Light and dark theme, following the device setting
- Home header with a clock and **Continue watching**, which resumes the last unfinished video (95% counts as finished)
- Subject banner with the picture and title of the focused video
- Subjects ordered by videos watched on this device; one moves up only when it has 25 more than the subject above
- Side navigation drawer with **Home** and the app version
- A video that is already playing is not interrupted when the connection drops
- Search within the selected subject, with results in a grid
- Three video cards across the screen in every row and in search results
- Saved subjects, topics, and first lesson pages shown at once when available, then refreshed from the server
- Full-screen YouTube playback with TV-friendly controls
- Screen stays awake while the app is open
- Sign in with a phone: choose **Sign in** in the side drawer, scan the QR code and confirm on the website
- **Profiles**: several accounts on one TV; switch, add and sign out from the side drawer. Each has its own history
- The name of the profile in use in the side drawer
- A profile signed out on the website's *My devices* page is removed from the TV: while the app is open within about 30 seconds, and before anything is shown when the app or TV is turned back on
- Without a connection to the server, accounts are not shown (they return once it can be reached)
- A TV has limited access: lessons, schedule, class subjects and the user's name, nothing that changes the account. Email addresses are shown masked
- **Today**: how much of the day is done, today's lessons and the unfinished earlier ones as a list (student accounts); selecting one plays its video
- **Calendar**: the week's days with their progress on the left, the lessons of the chosen day on the right
- A lesson from Today or Calendar left in the middle goes on from there (also with the **Continue** button at the top); watched to the end, a theory lesson becomes **✓ Done**; others keep their status until finished on the website (also when an assigned lesson is opened from the home or a subject page). Unfinished lessons of past days, and those days, are red
- Every player saves positions the same way, on this TV only; they are deleted after a week without being watched
- Signed in as a student, the home page lists all the class's subjects first, also those that are not public or have no lessons yet, then the public ones
- **Library**: categories and search, their things that have videos, and a page per thing with its videos and the "About" text (no sign-in needed)

## Requirements

- Android Studio, or the Android SDK with platform 37.1
- JDK 17 or newer
- An Android TV device or emulator running Android 8.0 (API 26) or newer
- A network connection

The Gradle wrapper is included, so you don't need to install Gradle.

## Build and run

Open the project in Android Studio and run the `app` configuration, or use the command line:

```sh
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

For command-line builds, the SDK location must be set in `local.properties` (`sdk.dir=...`) or in the `ANDROID_HOME` environment variable. Android Studio creates `local.properties` for you.

`./gradlew :app:assembleRelease` produces an unsigned APK, because no release signing is configured.

## Controls

### Browsing

- On the home page, select a video to play it, or the subject card at the start of a row to see its topics.
- Press Back on a subject, or choose **Home** in the drawer, to return to the home page.
- On a subject page, move up and down between topics, and left and right between videos.
- Select the search field to type, then press the keyboard's search key. **Clear search** resets it.
- Select a lesson card to play its video.

### Player

| Remote key | Controls hidden | Controls shown |
| --- | --- | --- |
| OK, Up, Down | Show controls | Use or move between controls |
| Left, Right | Seek and show controls | Move between buttons; seek when the progress line is focused |
| Rewind, Fast-forward | Seek | Seek |
| Play, Pause, Play/Pause | Control playback | Control playback |
| Back | Close the player | Hide controls |

A single press seeks 5 seconds. Holding the key seeks continuously and speeds up over time. Controls hide after 4 seconds during playback.

With touch or a mouse, click the video to show or hide the controls, and click the progress line to seek.

## Backend

The app reads from `https://api-school.stabrise.com/`:

| Endpoint | Returns |
| --- | --- |
| `GET api/public/subjects` | Subjects |
| `GET api/public/subjects/{subject_id}/lesson-topics` | Topics of a subject |
| `GET api/public/subjects/{subject_id}/lessons-page` | A page of lessons (`topic_id`, `q`, `limit`, `offset`) |
| `GET api/public/lessons/{lesson_id}` | Lesson details |
| `POST api/auth/device` | Starts a QR sign-in |
| `POST api/auth/device/token` | Polled until the phone confirms; returns the tokens |
| `POST api/auth/device/refresh` | New tokens (called at app start) |
| `POST api/auth/device/logout` | Signs the TV out |
| `GET api/auth/me` | The user's name (signed in) |
| `GET api/schedule/today`, `GET api/schedule/calendar` | Lessons of today and of a week (signed in) |
| `GET api/student-lessons/{id}` | A scheduled lesson; marks it as started (signed in) |
| `POST api/student-lessons/{id}/confirm-understanding` | Completes a theory lesson watched to the end (signed in) |
| `GET api/academics/my-subjects` | The class's subjects (signed in) |
| `GET api/student-lessons/subjects/{id}/lesson-topics`, `.../lessons-page` | Topics and lessons of a class subject that is not public (signed in) |
| `GET api/student-lessons/lessons/{id}/preview` | A lesson of such a subject not assigned yet (signed in) |
| `GET api/preschool/library/index` | The library's things |
| `GET api/preschool/continents/things/{key}` | One thing: videos and text |

The base URL is set in `SchoolApi.kt`.

The API has no dedicated video field. The app takes the first YouTube link it finds in the lesson content, then in the materials, then in the task content. A lesson without such a link shows "This lesson has no video".

## Project structure

Sources are in `app/src/main/java/com/stabrise/school/`:

| Path | Purpose |
| --- | --- |
| `MainActivity.kt` | Entry point and browsing UI |
| `data/SchoolApi.kt` | Retrofit service and HTTP cache |
| `data/SchoolModels.kt` | API models and YouTube link extraction |
| `data/WatchStats.kt` | Videos opened per subject, saved on the device |
| `data/ContinueWatching.kt` | Unfinished videos and their positions, saved on the device |
| `ui/SchoolTvViewModel.kt` | Screen state and loading |
| `ui/VideoPlayer.kt` | YouTube player and playback controls |
| `ui/theme/` | Colors, typography, and theme |

## Tech stack

Kotlin, Jetpack Compose, Compose for TV (Material 3), Retrofit with Gson, Coil, and a WebView running the YouTube IFrame API. Library versions are listed in `gradle/libs.versions.toml`.
