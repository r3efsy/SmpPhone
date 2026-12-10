# SMP Phone (Fabric 26.2 / 26.3)

A phone for your SMP. Press **M** (rebindable in Controls) to open it.

The phone sits in your hand at the bottom-left of the screen and the world stays visible behind it.
Click outside the phone (or press M again) to put it away. It opens on a lock screen with your
notifications; tap to unlock.

## Apps
- **Messages**: text anyone online. Chats with bubbles, unread badges and a pop-down banner when the phone is closed.
- **Phone**: call anyone online. Ringtone, accept/decline, call timer, recents with missed calls.
- **FaceTime**: video call. You see the other player's live 3D model (skin, armor, held item, crouching), their head turning and looking up/down with theirs, in front of a background matching where they are (overworld day/night/rain, Nether, End). Your own model shows picture-in-picture. You can turn your camera off.
- **Contacts**: favorites first, then online, then everyone you've met. The contact card has message / call / video / share location, plus Username, Contact since, a per-contact Ringtone (tap to change and preview) and Add to Favorites.

Chats, contacts, favorites, ringtones and recent calls are saved per server in `config/smpphone/`.

While in a call you can go home or into Messages; the island at the top turns into a green call pill (tap it to go back).

## Voice
Calls and FaceTime use **Simple Voice Chat** for real voice if it's installed on the server and clients:
both players are put in a private, isolated voice group for the call. Without it, calls still
connect (and FaceTime still works), but there's no voice.

## Install
Put `SmpPhone-1.0.0.jar` and Fabric API in the `mods` folder of the **server and every player**.
Players without the mod still get texts in their chat, but can't be called.

## Build
Needs **Java 25**. One source tree builds either version:
```
./gradlew build              -> build/libs/SmpPhone-1.0.0+26.3.jar
./gradlew build -Pmc=26.2    -> build/libs/SmpPhone-1.0.0+26.2.jar
```
(Windows: `gradlew.bat build` / `gradlew.bat build -Pmc=26.2`)

Run `./gradlew clean` between the two builds. Use the 26.2 jar on 26.2 and the 26.3 jar on 26.3.

## Versions
- 26.2: Fabric Loader 0.20.1, Fabric API 0.161.1+26.2
- 26.3: Fabric Loader 0.20.1, Fabric API 0.169.0+26.3

The only version-specific code is `src/compat/<version>/.../Keys.java` (26.3 moved keyboard input to SDL).

## Mixed versions (ViaVersion)
Normally everyone on a server plays the server's version. If the server runs ViaVersion /
ViaBackwards so players on other versions can join, the phone still works between them,
as long as each player has the SMP Phone jar for their own Minecraft version. All phone
packets only carry text, IDs and numbers (no version-specific item data).
