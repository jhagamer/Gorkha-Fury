# Gurkha Fury (native Android)

Kotlin + Jetpack Compose (Material 3 / Material You, Material Motion) with a C++17 core (`app/src/main/cpp`) over JNI.
Backend: Supabase project `gurkha-fury` (REST, Storage, Realtime, edge functions `auth`, `ai`, `agent`).

## Build
- GitHub: push to `main`, run the "Build Android" workflow (`.github/workflows/build.yaml`). The APK is the `GurkhaFury-apk` artifact.
- Tag `v1.0.0` to attach the APK to a GitHub Release.
- Signing: add secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (use your old key so the app updates in place).
- Local: `gradle :app:assembleDebug` (JDK 17, Android SDK 35, NDK 27, CMake 3.22).

## C++ core tests
`g++ -std=c++17 -O2 -fsanitize=address,undefined app/src/main/cpp/core.cpp app/src/main/cpp/tests/core_test.cpp -o t && ./t`

## Pages
Home (role widgets), Chat (DM/groups, ticks in DMs, long-press menu, GIF/stickers, profile cards), Agent (admin/coach/manager),
Hub (leaderboard + radar, admin/manager/coach), News, Settings (profile, GIF avatar, username, password, appearance).

## Needs an AI key
Agent chat and "add players from an image" need a provider key in the Admin AI settings (tasks: agent_chat, vision_emails, summarize_history).

## v9 notes
- Package id is `com.gurkhafury.app` again; `app/google-services.json` now has both `com.gurkhafury.app` and `gg.gurkhafury.app`, so push works with this id. Reinstall over the old app is fine.
- Chat pushes are data-only: the app builds the notification with an inline Reply box and Mark as read. Old APKs show no chat notification.
- Chat list: admins only see DMs they are in; "Delete chat" really clears the chat for you. Scrims can be deleted from the Scrims screen.
- Calls: audio output picker, profile pictures, icon bubble, call log (call_join / call_leave RPCs, call_sessions table).
- Animated background (Settings, Appearance) with mesh gradient, aurora shader (Android 13+), bokeh dust, glow and vignette.

## v10 notes
- In-app updater (`data/Updater.kt`): checks GitHub Releases of jhagamer/Gorkha-Fury at start (every 6 h) and from Settings, App updates. Publish a release tagged like `v1.0.0` with the APK attached; the workflow builds it with version 1.0.0. Updates only install if every release is signed with the SAME key: add the KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS and KEY_PASSWORD repository secrets.
- Coach panel is now the Hub: groups by game, group details (website button, players, role and hero/guns table), Strategy Ground web view with a draggable roster overlay. Players tab keeps the flat list.
- Admin toolkit is a menu: Register / Remove, and URLs / Game (links stored in `game_urls`).

## v11 notes
- Build fixes from the CI runs: `updateAmbient` (JVM clash with the generated setter), and release signing that falls back to the debug key unless every secret is present and the key opens.
- Managers and coaches only see players assigned to them (or sharing a lineup or chat); starting a DM with another player is refused.
- Lineups use slot `starter` / `sub` (the old `main` broke the check constraint). Group player picker lists only players of the group's game; the coach chart lists only the player's own games.
- First-login hero / gun picker for players (Settings, My heroes / guns reopens it). Manager Kit: Schedule Manager (with Agent shortcut), Stats Editor, Hero / Gun / Essential list (Export blueprint first, then New).

## v12 notes
- Agent admin powers (edge function `agent` v5, table `agent_pushes`, `push` handles `agent_pushes`): send_push, assign_players, change_role, set_status, reset_code, delete_member, delete_news, delete_scrim, set_game_url, create_lineup, set_lineup_players, remove_players. Every action waits for a confirm card that shows names; admin can never act on their own account. Group message reading is NOT built.
- UI follows the premium-ui-motion skill: Elevated Dark / Editorial theme lock (charcoal #0E1116 to #21252D, off-white type, hairlines, single accent #FF4655), tight display tracking, 1.5 body line height, tabular figures, spring and press tokens (`ui/theme/Motion.kt`, `Tokens.kt`), skeleton shimmer for loading, reduced-motion handling, selection tick on tabs. Wallpaper colours are now off by default; light theme only when "Match phone light / dark" is on.

## v13 notes
- Hero / Gun / Essential lists are per game (Manager Kit): pick a game chip (or General for the older all-games list), Export that game's blueprint, upload, Save. Players are asked, per game they play, at first login and from Settings, My heroes / guns. Profiles show heroes grouped by game.
- Call log moved from Settings to the Chat tab (clock icon in the top bar). The Home chip stays.
