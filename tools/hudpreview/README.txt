HUD preview tool (not part of the mod jar)

Runs the mod's own Marks HUD classes (src/llmarks/client/hud: BalanceHud, HudCanvas, HudFrame, Anim, HudSounds; no
Minecraft classes needed) and draws what they draw into PNG frames, using Minecraft's ascii font and vanilla HUD sprites
for the scene. It is a picture of the drawing code, not a game window: no shaders, no blur, no other mods.

Build and run (Java 21):
  javac -d /tmp/pv/cls src/llmarks/client/hud/{BalanceHud,HudCanvas,HudFrame,Anim,HudSounds}.java tools/hudpreview/HudPreview.java
  java -cp /tmp/pv/cls HudPreview <mc assets dir> src/assets/llfixes/textures/gui/marks/hud <out dir> flash|scales

<mc assets dir> is an unzipped Minecraft 1.21.1 client resources jar (for example build/moddev/artifacts/
neoforge-*-client-extra-aka-minecraft-resources.jar after a Gradle build): it needs assets/minecraft/font/include/
default.json, textures/font/ascii.png, textures/gui/sprites/hud/ and a few item textures.
