# Changelog

The version lives in `VERSION`; both programs and the server read it from there. To release: raise it here and in
`VERSION`, then run `release.cmd`. Nevatch.exe updates by file hash; the Android app by version (its versionCode
comes from `VERSION`), so raise the number whenever the Android app changes.

## 1.6.0 — 2026-12-01

Collects the 1.5.x work (Block ads, updates from your server for Windows and Android) into one release.

**Nevatch for Android**
- The screen shows which version you have (*Version 1.6.0*, at the bottom), so after an update it's easy to see
  it worked. Nevatch for Windows already shows it in *Settings* and says *Nevatch was updated* after an update.

Update the server to 1.6.0 and everyone is offered it the next time they start Nevatch (or with *Check for
updates*). Friends on 1.5.7 or 1.5.8 download it the old way, so on a slow link it can take a few minutes.

## 1.5.9 — 2026-12-01

**Nevatch** and **Nevatch for Android**
- Updates show how far the download got (*Downloading it from your server… 6.2 of 13.4 MB* on Windows, *Downloading
  Nevatch 1.5.9… 35%* on Android). The update travels through the VPN like everything else, so on a slow link or
  with a speed limit it takes a while (14 MB at 2 Mbit/s is about a minute); now that looks slow instead of stuck.
- A download that stalls (no data for 20 seconds) or breaks picks up where it stopped instead of starting over.
  Before, a stalled download waited 2 minutes, gave up, and began again from zero on the next connect.

**Nevatch Server**
- Update downloads can be resumed (`Range` requests on `/download` and `/android/download`).

Friends on 1.5.7 and 1.5.8 still download 1.5.9 the old way (no progress, no resuming), so it can take a few minutes
on a slow link; let it finish. From 1.5.9 on, updates show progress and resume.

## 1.5.8 — 2026-12-01

**Nevatch** and **Nevatch for Android**
- Updates are offered, not pushed. Each app asks your server once when it starts and connects; after that only the
  new **Check for updates** button asks (in *Settings* on Windows, at the bottom of the screen on Android). The
  daily check is gone.
- A newer version shows as *Nevatch 1.5.8 is available* with an **Install** button (Windows: in Settings, with a
  notification after the startup check; Android: *Install update 1.5.8* and a notification). Nothing is downloaded
  or installed until it's clicked; then Nevatch restarts into it and connects again. Windows used to install
  updates by itself.
- On Android the update is now downloaded only when you tap Install, so it doesn't use mobile data unasked.

**Nevatch Server**
- Says which version it offers (`version` in `update.nevatch/check`), so Nevatch can name it.

Update the server first. Apps on 1.5.7 then pick up 1.5.8 the old way, one last time: Nevatch for Windows installs it
by itself when it next starts and connects; Android shows *Install update 1.5.8*. From 1.5.8 on, both ask first.

## 1.5.7 — 2026-12-01

**Nevatch for Android**
- Updates from your server, like on Windows: once when it connects after the app starts, then once a day while it
  stays connected, the app asks the server for a newer version. If there is one it downloads it through the VPN,
  checks it, and shows **Install update** (and a notification). One tap, Android asks to confirm, and the app is
  replaced and connects again by itself. The first time, Android asks to allow Nevatch to install apps.
  Phones on 1.5.6 or older don't have this yet: install this version by hand once.
- The APK is about 8 MB smaller: it no longer carries Xray's geoip and geosite files, which Nevatch never used.

**Nevatch**
- Asks the server for an update when it starts and connects, then at most once a day, instead of on every
  (re)connect and every 6 hours. A dropped connection that comes back no longer asks again.

**Nevatch Server**
- Offers the Android app as an update (`update.nevatch/android/check` and `/android/download`, from
  `client/dist/Nevatch-Android.apk`). Both server packages (Windows and Docker/Podman) carry the APK, so the Windows
  server download is about 40 MB bigger.

**Building**
- The Android build takes its version from `VERSION` (versionCode 1.5.7 → 10507) and copies the APK with its version
  to `client/dist/`, where the server offers it: building it publishes it, like `client\build.cmd` for Nevatch.exe.
  `release.cmd` builds it too and puts it in `release\<version>\`.

Update the server so it offers the APK (Windows: the new `Nevatch-Server-1.5.7.exe`; Docker/Podman: unzip the new
package and rebuild). Nevatch for Windows updates itself the next time it starts and connects. On Android, install
`Nevatch-Android-1.5.7.apk` by hand this once; later versions arrive through the server.

## 1.5.6 — 2026-12-01

**Nevatch** and **Nevatch for Android**
- *Block ads*: a switch (in *Settings* on Windows, on the main screen on Android) that stops most ads and trackers
  on websites and in apps. It's off unless turned on. It uses the community-kept list from Xray's own data
  (`category-ads-all`), refusing those sites by name, so it can't stop YouTube ads, which come from the same servers
  as the videos. If a site or app stops working, turn it off again. With *Only chosen apps* it applies to those apps
  only and switches without reconnecting; in the other modes Nevatch reconnects for a moment.

**Building**
- `node server/setup.js` makes the ad list `shared/adblock/ads.dat` (27 KB, cut out of the geosite.dat in the Xray
  release). It's kept in git because the Android build uses it too; delete it and run setup again to refresh it.

The server is the same as in 1.5.5. Nevatch for Windows updates itself the next time it connects; on Android,
install `Nevatch-Android-1.5.6.apk` over the old app.

## 1.5.5 — 2026-11-28

**Nevatch Server**
- No more crashes on Podman: the lag check's ping was refused there (no `NET_RAW` permission by default), and that
  took the whole server down every few minutes, logging everyone out of the console and dropping VPN connections.
  A ping or Xray command that can't run now just counts as no answer. The Docker package also asks for `NET_RAW`,
  so the lag numbers work on Podman too.
- Someone on a poor connection no longer fills the log with "connected" and "disconnected" over and over. A few
  lost pings in a row counted as a disconnect even while Xray kept carrying their traffic; now traffic counts as
  well, and the server waits 25 seconds without any sign of life instead of 15.

## 1.5.4 — 2026-11-09

**Nevatch Server**
- A friendlier web console: a logo, an icon for each section, rounder cards, and a round badge with each person's
  first letter that shows whether they're online. Steps still to do in the setup checklist stand out in amber, and
  the lag verdicts ("All good.") are coloured labels.

The friend's app and the Android app are the same as in 1.5.3.

## 1.5.3 — 2026-11-07

**Nevatch for Android** (new)
- `Nevatch-Android-<version>.apk`: the Nevatch app for Android phones. Paste the key or scan its QR code, then
  tap Connect.

**Nevatch**
- A cleaner sidebar: the name at the top is gone, and the status at the bottom is a simple card with a health
  bar: green when connected, orange when unstable or reconnecting, red when not connected.
- *Use on phone* on the Servers page shows your key as a QR code. Scan it with the Nevatch app on your phone (or
  v2rayNG, Hiddify, Streisand) and the phone is set up too.
- Tells the server which device it runs on (the PC's name, Windows version and Nevatch version), for the server's
  device list.
- When the connection breaks, Nevatch no longer gives up after 10 minutes. It keeps trying, less often the longer the
  outage lasts: every 10 s, then every 30 s, then every 5 minutes. While the server is down, each try is only a
  quick check whether it answers, so waiting costs almost no battery.

**Nevatch Server**
- People shows how many devices each person has connected. Click it to see each device: its name, system, app
  version, and when it was connected or last seen. Phone apps like v2rayNG don't say which device they run on;
  they show up as *Another app*.

## 1.4.2 — 2026-11-07

**Nevatch**
- The slogan is gone from the sidebar. The About page now says what Nevatch is.

## 1.4.1 — 2026-11-07

**Nevatch Server**
- A clearer Lag page: each card shows the name and a short verdict ("All good.") on one line, the graph, and the
  latest value of each line. The long "usually / worst" lines and the avg, min, max and jitter numbers are gone.
- The same for the Lag card in the web console.

The friend's app is the same as in 1.4.0.

## 1.4.0 — 2026-11-07

**Nevatch Server**
- No Node.js needed: `Nevatch-Server-<version>.exe` now has Node.js packed inside. Download it and double-click.
- One app for everyone: the per-person *Download for Windows* button is gone. Send your friends `Nevatch-<version>.exe`
  and their key (*Copy key*); they paste it with *Add key*. Friends who already have Nevatch don't need to do anything.

**Both**
- The shape behind the shield keeps turning slowly while connected (Nevatch) or running (Nevatch Server), not only
  while connecting. It rests while the window is minimized or hidden next to the clock.

## 1.3.2 — 2026-11-07

**Nevatch**
- *Only chosen apps* no longer cuts off the other apps' connections when you connect, disconnect, or while it
  reconnects. Nevatch's network adapter now stays on until you quit or change mode or server; disconnecting just
  sends the chosen apps direct again. An app that was already open when you connect keeps its direct connections
  until it reconnects (restart it if needed).
- Adding or removing an app while connected takes effect straight away, without reconnecting.

## 1.3.1 — 2026-11-07

**Nevatch Server**
- The single-file `Nevatch-Server-<version>.exe` no longer makes new keys when it can't find the server folder's
  data in the registry: it also looks for `server\data` up to four folders above itself (so a release in
  `release\<version>\` keeps the keys everyone already has). Before, it quietly started with a fresh set and every
  key handed out stopped working.
- The Log says which data folder (keys and people) the server is using when it starts.

## 1.3.0 — 2026-11-07

**Nevatch**
- Updates on connect: every time you connect, Nevatch asks the server for a newer version. If there is one, it
  downloads it first ("Downloading the new Nevatch from your server…"), installs it, restarts and connects again
  by itself. If the download fails, it stays connected on the old version and tries again next time.

**Both**
- Slim, rounded scroll bars instead of Windows' grey ones: on the server's Settings and Lag pages, the Log, the
  Monitor list and every other list.
- The line under the logo in the sidebar now lines up with the line under each page's title.

**Nevatch Server**
- Opening Nevatch Server no longer turns the server on by itself; click **Start server**. With *Start with Windows*
  on, it still starts the server when you sign in.
- The shield on Home sits lower, with room above it, instead of touching the top edge.
- Lag page: a taller graph that zooms in on small numbers (down to a 5 ms scale), ms labels and gridlines, a
  minute scale underneath, and for each line now / average / min / max / jitter / lost.

## 1.2.0 — 2026-11-07

**Nevatch Server**
- One file for Windows: `Nevatch-Server-<version>.exe` carries the server, Xray and Nevatch.exe inside. Double-click
  and it runs; nothing to unzip or download (Node.js is still needed). On a PC that ran the server from its folder
  before, it uses the same keys and people.
- The server starts as soon as Nevatch Server opens.
- Web console: on the first start you choose **open** (no password, works on this PC only) or a **password** (also
  works from other devices at home). Change it any time in *Settings → Web console*. The window itself never asks.
- The public address is detected by itself on the first start.
- A release is now three files: `Nevatch-<version>.exe`, `Nevatch-Server-<version>.exe` and
  `Nevatch-Server-Docker-<version>.zip`.

## 1.1.0 — 2026-11-07

- New look: deep navy colors and a calmer Home page — a soft shape behind the shield instead of the world map and
  ring, a flatter Connect button, and an *Activity* card with the last log lines (click it for the full log).
  Nevatch Server's Home shows the same activity card.
- Home shows the live ping in a small badge under the status ("48 ms · good"). When answers get lost or the ping
  stays high, the badge, the shield and the sidebar dot turn orange ("Connected, unstable").
- Reconnecting: first try after 2 s, then every 10 s. After 10 minutes Nevatch stops and shows Disconnected, and
  starts trying again by itself when the network comes back or the PC wakes. A failed connect at startup keeps
  trying the same way.
- Sidebar order: Home, Apps, Lag, Servers, Log, Settings, Monitor, About.

## 1.0.1 — 2026-11-07

- Nevatch's own popups in the corner of the screen replace Windows' balloons: when the window goes to the tray,
  when the connection is lost or comes back, and after an update. Dark card with the logo, a colored accent, a
  bar that runs down until it closes; it waits while the mouse is on it, and clicking it opens Nevatch.
- The sidebar no longer has the separate logo strip; the logo sits next to the name, and the sidebar is narrower.

## 1.0.0 — 2026-11-07

First numbered release (earlier builds were numbered 1.1 to 1.7 for Nevatch and 1.3 for Nevatch Server).

**Nevatch**
- Reconnects by itself when the connection to the server breaks: tries again after 2, 5, 10 and 20 s, then every
  30 s, until it works or you click *Stop trying*. The internet works without the VPN in between. Tries straight
  away when the network comes back or the PC wakes from sleep.
- A red bar at the top says what went wrong (for example "No answer from the server for 18 s"), with
  *Reconnect now*; failed connects show the reason with *Show log*.
- New dark look in the style of Discord: a logo rail, channel-style pages, a status panel with a colored dot,
  green switches, a dark title bar.

**Nevatch Server**
- Same dark look in the Windows launcher.
- Docker package: `VPN_PORT`, `PUBLIC_HOST` and `ADMIN_PASSWORD` settings, `setup.js --server-only`.
- The server log and the console's status pill (hover it) show the version; the console locks the port field
  when `VPN_PORT` sets it.
