# Mars Phone (Fabric, Minecraft 26.2)

A realistic smartphone for Minecraft. **Client-side only**: works on vanilla and Paper servers, no server mod or plugin.

## Install
Put `MarsPhone-1.0.0+26.2.jar` and **Fabric API** in your `mods` folder (Fabric Loader 0.20.1+, Java 25).
Only players who want to use the phone need it. To message someone, they need it too.

## Controls
| Key | Phone state | What happens |
|---|---|---|
| **K** | put away | opens **Focus** (big, centered, cursor out) |
| **K** | Focus | back to **held in hand** (walk and look around, 3D phone in your off hand) |
| **K** | held / corner | Focus again |
| **Esc** | Focus | minimizes to the **top-left corner** (live mini phone on the HUD) |
| **Esc** | held | pause menu opens as normal, and the phone moves to the corner |
| **Backspace** | held / corner | put the phone away (also: the phone's power button) |
| Backspace | Focus | back inside the app |

Rebind them under Controls → *Mars Phone*. While a text box is focused, K types a "k".
Click outside the text box (or press Esc) to leave it. WASD still works in Focus, so you can walk while texting.

**Hands and shield:** the phone sits in the hand opposite your main hand (left if you're right-handed),
in first and third person. When you raise a shield (either hand) or use your off-hand item, the phone
lowers and the shield comes up with vanilla's animation. The corner view ducks away while blocking.
The 3D phone's screen follows the app you have open.

## Apps
- **Camera**: in Focus it becomes a full-window viewfinder. Right-drag to aim, WASD to move, click the shutter or press Enter.
  Photos are taken at the game's **real framebuffer resolution** (e.g. 2560×1440) with the HUD, hand and
  phone hidden for the shot. Framing: full window, portrait 3:4 or square (cropped at full res, never scaled).
  Saved to `.minecraft/screenshots/marsphone/`.
- **Photos**: thumbnails grid, full-resolution viewer, fullscreen view, delete.
- **Messages**: chats with bubbles, read state, delivery ticks. Click or right-click **your** message to
  **edit** (shows "Edited" for both people) or **delete for everyone**. **GIF** button: paste any GIF link, or search.
- **Contacts**: add by username or from the "Online now" list. Your phone sends a hidden hello; if they
  run Mars Phone, theirs answers and they become a confirmed contact.
- **Settings**: photo framing, banners, GIF keys, GIF safety, message pacing, clear chats.

## How messaging works without a server mod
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
