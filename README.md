# SpotCheck

SpotCheck helps students find nearby amenities on Grounds and compare ratings from other students. Each listing is a single facility, so two study rooms on different floors of the same library have separate reviews and averages. Built for CS 4720 (Fall 2026). Project page: https://valemon07.github.io/SpotCheck/

**Download:** [SpotCheck.apk](https://github.com/valemon07/SpotCheck/releases/latest/download/SpotCheck.apk) (Android 8.1 or newer). See [Releases](https://github.com/valemon07/SpotCheck/releases) for all versions.

## Features

- Email/password and Google sign-in
- Explore screen with an interactive map and a list, search, category filters, and sorting by rating, distance, or name
- Map pins show how many facilities each building has. Tap a pin to list that building's facilities, or recenter on your location
- Facility details with dated community reviews, plus write, edit, and delete for your own review (one per facility, anonymous)
- Share a facility recommendation through the Android share sheet
- Settings stored in DataStore: distance units, default category, default map or list view, and light, dark, or system theme
- "Missing a spot?" lets users suggest a building or facility that isn't listed yet

## Stack

Kotlin, Jetpack Compose, Material 3 Expressive, Firebase Authentication, Cloud Firestore, Credential Manager, Maps Compose, fused location, Preferences DataStore.

## Setup (for building from source)

1. Add your own `app/google-services.json` from a Firebase project with Email/Password and Google sign-in enabled. Register the SHA-1 of your signing key.
2. Add a Maps SDK for Android key to `local.properties`:
   ```
   MAPS_API_KEY=your_key
   ```
3. Deploy the security rules:
   ```
   npx firebase-tools deploy --only firestore:rules
   ```
4. Seed buildings and facilities through the Firebase Console. See `docs/seed-data.md`. Clients cannot write to the catalog.
5. Build and run:
   ```
   ./gradlew installDebug
   ```

Requires Android 8.1 (API 27) or newer.

## Data model

```
users/{uid}
buildings/{buildingId}
buildings/{buildingId}/facilities/{facilityId}
buildings/{buildingId}/facilities/{facilityId}/reviews/{uid}
```

Ratings are computed from reviews with Firestore aggregate queries. Rules let signed-in users read everything, and only the review author can write their own review. Missing-spot suggestions go to a separate `reports` collection that signed-in users can create in but not read.

Facility locations come from public UVA sources: the UVA Facilities Management map service (single-occupant restrooms and water bottle fill stations) and UVA Library room-booking and library pages (study rooms).

## AI usage

Claude Code helped with parts of the implementation (including the Navigation 3 migration, the map, and the settings), the Firestore security rules, the one-off scripts (not included) that built the seed data from UVA sources, and documentation such as this README. All code was reviewed by the author (me), and the architecture was also designed by me.
