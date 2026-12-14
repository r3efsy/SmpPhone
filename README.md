# Mars Phone (Fabric, Minecraft 26.2)

A realistic smartphone for Minecraft. **Client-side only**: works on vanilla and Paper servers, no server mod or plugin.

## Install
Put `MarsPhone-1.0.0+26.2.jar` and **Fabric API** in your `mods` folder (Fabric Loader 0.20.1+, Java 25).
Only players who want to use the phone need it. To message someone, they need it too.

## Controls
| Key | Phone state | What happens |
|---|---|---|
| **K** | put away / held / corner | **Focus**: the 3D phone moves to the middle of your view, cursor out, click its screen |
| **K** | Focus | back to **held in hand** (off hand, angled toward you) |
| **Esc** | Focus | the 3D phone docks in the **top-left corner** (Esc while held still opens the pause menu, and the phone docks) |
| **Backspace** | held / corner | put it away (also the phone's power button) |
| Backspace | Focus | back inside the app |

There is no flat menu: the OS is drawn on the real 3D phone's screen, and your clicks are ray-cast onto it.
While a text field is active, K types "k"; click off the field to leave it. WASD works in Focus. In Camera, right-drag to aim.
Shield priority: raise a shield (either hand) and the phone lowers, then the shield comes up with vanilla's animation.

## Apps
- **Messages** (iMessage style): bubbles, GIFs, **photos**, Delivered / **Read 6:29 PM**, edit and undo send (click or right-click your bubble).
- **FaceTime**: Recents (incoming/outgoing/missed/declined), ring, accept/decline, in-call screen with picture-in-picture,
  mute / speaker / camera / flip / message / end.
- **Camera**: live viewfinder inside the phone, PHOTO / SELFIE (front camera), zoom 1-5x, 3:4 / 16:9 / 1:1, grid, timer.
  Photos are saved at the game's real resolution, cropped exactly like the viewfinder, to `screenshots/marsphone/`.
- **Photos**: library, viewer (date, time, biome), **Send to…** a contact, delete.
- **Contacts** (skin heads, online now, contact card), **Clock**, **Settings** (profile, banners, GIF keys).
- Notifications: banner on the phone, Notification Centre (tap the clock), and the dark in-game notification in the top-left.

Front camera: Minecraft renders one view per frame, so the selfie camera switches the game to the F5 front view while it's on,
and keeps the phone in your hand. Your view comes back when you flip, leave the app, or end the call.

## How messaging works without a server mod
FaceTime limits: /msg carries about 150 bytes/s, so live video/voice between players is impossible without a server relay; the call shows the other player's skin and their mute/camera state, and your own camera (picture-in-picture) is real. Photos are sent as ~4 KB JPEGs (about 10-15 seconds).

Every phone packet is a normal private message: `/msg <player> #mp1 <op> <id> <part>/<parts> <data>`.
Both phones hide these lines from chat. The sender's identity comes from the server, so it can't be faked,
and only the author can edit or delete a message. Long messages are split into parts. Commands are
paced (default 1.1 s) to stay under vanilla/Paper spam limits. Messages to offline contacts wait and
send when they come back. Messages are only sent to confirmed contacts, so players without the mod never
see raw lines (except the one contact request). Needs `/msg` to be allowed on the server; plugin
replacements like EssentialsX `/msg` work too.

Chats are saved per server in `config/marsphone/chats/`.

## GIFs
Tenor's public API shut down on June 30, 2026, so search uses **KLIPY** (free key: klipy.com/developers)
or **GIPHY** (developers.giphy.com). Put a key in the phone's Settings. Pasting a GIF link always works,
no key needed. For safety, received GIFs only download from well-known GIF hosts (KLIPY, GIPHY, Tenor
media, Imgur, Discord CDN…) unless you turn on "GIFs from any site". Downloads are capped at 8 MB and 90 frames.

## Code layout (adding features)
```
dev.marsphone
├─ MarsPhoneClient       entrypoint: keybinds, events, tick
├─ core/                 PhoneController (K/Esc state machine), PhoneView
├─ render/               HeldPhone (in-hand stack, shield yield), Textures (dynamic textures)
├─ mixin/                ItemInHandRendererMixin (1st person), LivingEntityMixin (3rd person)
├─ ui/                   PhoneOS (shell + home screen), PhoneScreen (focus), PhoneHud (corner, banners), Gfx
├─ apps/                 PhoneApp interface, AppRegistry, Camera/Photos/Messages/Contacts/Settings
├─ camera/               PhotoCapture (framebuffer), PhotoStore (library + thumbnails)
├─ msg/                  MessageStore (contacts, chats), Transport (/msg protocol)
└─ gif/                  GifCache, GifDecoder, GifSearch, Http
```
**New app:** implement `PhoneApp` (id, name, color, icon, `render(AppContext)`), then add
`register(new YourApp())` in `AppRegistry.registerDefaults()`. It appears on the home screen and gets
clicks (`c.hit`), scrolling, the text box (`c.input`), back navigation, an optional fullscreen mode,
and its own 3D screen texture via `modelState()` (add a case to `assets/marsphone/items/phone.json`).

**New message type:** add an op letter in `Transport.handle` and a sender method like `sendGif`.

## Libraries and 26.2 specifics
No extra libraries. GIF decoding uses the JDK's `javax.imageio`, HTTP uses `java.net.http`, and JSON uses the Gson
bundled with Minecraft. Minecraft 26.x is unobfuscated, so the code uses Mojang's names directly, with no mappings.
26.x APIs used: `GuiGraphicsExtractor` (formerly GuiGraphics), `Screen.extractRenderState`/`extractBackground`,
`mc.gui.screen()`/`mc.gui.setScreen()`, `KeyMapping.Category`, `InputConstants.Type.KEYSYM` (26.3 renames
keyboard input to `KEYBOARD`), `KeyEvent`/`MouseButtonEvent`, `Identifier`, the `item_model` and
`custom_model_data` item components, `Screenshot.takeScreenshot(mainRenderTarget(), …)`, Fabric
`HudElementRegistry`, `KeyMappingHelper` and `ClientReceiveMessageEvents`.

## Build
Java 25: `./gradlew build` → `build/libs/MarsPhone-1.0.0+26.2.jar`. GitHub Actions builds it on every push.
