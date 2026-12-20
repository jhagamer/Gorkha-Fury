# Gurkha Fury (native Android)

Kotlin + Jetpack Compose (Material 3 / Material You, Material Motion) with a C++17 core (`app/src/main/cpp`) over JNI.
Backend: Supabase project `gurkha-fury` (REST, Storage, Realtime, edge functions `auth`, `ai`, `agent`).

## Build
- GitHub: push to `main`, run the "Build Android" workflow (`.github/workflows/build.yaml`). The APK is the `GurkhaFury-apk` artifact.
- Tag `v1.0.0` to attach the APK to a GitHub Release.
- Signing: add secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` using the key that signed the installed app. Tagged releases fail if the key is missing or invalid; debug signing is only allowed for non-release builds.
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
- In-app updater (`data/Updater.kt`): checks GitHub Releases of jhagamer/Gorkha-Fury at start (every 6 h) and from Settings, App updates. Publish a release tagged like `v1.0.0` with the APK attached; the workflow builds it with version 1.0.0. Updates only install if every release is signed with the SAME key. Tagged builds fail unless the `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD` repository secrets correctly open the release key.
- Coach panel is now the Hub: groups by game, group details (website button, players, role and hero/guns table), Strategy Ground web view with a draggable roster overlay. Players tab keeps the flat list.
- Admin toolkit is a menu: Register / Remove, and URLs / Game (links stored in `game_urls`).

## v11 notes
- Build fixes from the CI runs: `updateAmbient` (JVM clash with the generated setter). Tagged releases now fail rather than falling back to the debug key if the release keystore secrets are invalid.
- Managers and coaches only see players assigned to them (or sharing a lineup or chat); starting a DM with another player is refused.
- Lineups use slot `starter` / `sub` (the old `main` broke the check constraint). Group player picker lists only players of the group's game; the coach chart lists only the player's own games.
- First-login hero / gun picker for players (Settings, My heroes / guns reopens it). Manager Kit: Schedule Manager (with Agent shortcut), Stats Editor, Hero / Gun / Essential list (Export blueprint first, then New).

## v12 notes
- Agent admin powers (edge function `agent` v5, table `agent_pushes`, `push` handles `agent_pushes`): send_push, assign_players, change_role, set_status, reset_code, delete_member, delete_news, delete_scrim, set_game_url, create_lineup, set_lineup_players, remove_players. Every action waits for a confirm card that shows names; admin can never act on their own account. Group message reading is NOT built.
- UI follows the premium-ui-motion skill: Elevated Dark / Editorial theme lock (charcoal #0E1116 to #21252D, off-white type, hairlines, single accent #FF4655), tight display tracking, 1.5 body line height, tabular figures, spring and press tokens (`ui/theme/Motion.kt`, `Tokens.kt`), skeleton shimmer for loading, reduced-motion handling, selection tick on tabs. Wallpaper colours are now off by default; light theme only when "Match phone light / dark" is on.

## v13 notes
- Hero / Gun / Essential lists are per game (Manager Kit): pick a game chip (or General for the older all-games list), Export that game's blueprint, upload, Save. Players are asked, per game they play, at first login and from Settings, My heroes / guns. Profiles show heroes grouped by game.
- Call log moved from Settings to the Chat tab (clock icon in the top bar). The Home chip stays.

## v14 notes
- Calls in chat: starting a call posts a small call card with a Join button (Open if you are in it); when the last person leaves, everyone sees "Call ended - mm:ss - N joined". Done in the database (`call_join`, `call_leave`, message kinds `call` and `call_end`, column `messages.meta`).
- Call screen: Share screen (Android MediaProjection through LiveKit), Add people (rings chat members or anyone you can see; table `call_invites`, RPC `call_invite`, the token function accepts invited people), More sheet (deafen, audio output, floating bubble).
- Backend fix: `agent_actions_kind_check` now allows all 18 Agent actions (the 12 admin ones were rejected by the database).
- New permission FOREGROUND_SERVICE_MEDIA_PROJECTION and LiveKit's ScreenCaptureService in the manifest. Not compiled here: run the GitHub build first.

## v15 notes
- Hero / gun picks (first login, Settings, My heroes / guns) now show in the coach panel: group roster rows, the Role / Hero table, the Strategy Ground roster card, and a name / role / hero-or-gun card on each coach player screen. A loadout the manager typed wins; otherwise the player's picks for that game are shown, falling back to their General list. In the group role editor the player's picks appear as tap-to-fill chips.
- Floating bubbles (call bubble and Strategy Ground roster button) behave like iOS AssistiveTouch: 44 dp, snap to the nearest side edge, fade to 35 % after 1.5 s untouched, wake on touch; the call bubble's menu folds away on an outside tap or after 4 s, and the bubble returns to where it was left.
- Strategy Ground website: third-party cookies, mixed content compatibility, DOM/database storage, popup (target=_blank) windows opened in the same view, file chooser for uploads, downloads, tel/mailto links, WebView user agent without "; wv", force-dark off, visible error page with Retry instead of a blank background, console / HTTP errors in logcat tag `Strategy`.
- Not compiled here: run the GitHub build first.
- Live updates: `player_heroes` and `lineup_players` are in the Supabase realtime publication and the app subscribes to them (plus `game_urls`), so picks and rosters refresh without reopening the screen.
- Group screen: each player row has a Remove (person-minus) button with a confirm; it only removes the player from that group.
- Agent: new action `remove_lineup_players {lineup_id, members}` (edge function `agent` v6, `agent_actions_kind_check` updated). It takes only the named players out of one lineup, unlike `set_lineup_players` (replaces the whole list) and `remove_players` (chat groups). Admin and manager can confirm it; the database rules decide which lineups a manager may change. The confirm card shows the lineup name and the player names. The agent now also receives [lineup_id, member_id] pairs, and asks which lineup when a player is in several.
