#!/bin/bash
# Prints Minecraft 26.2 / Fabric API signatures used by Mars Phone (debug aid).
J=~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar
CP=$J:$(find ~/.gradle/caches -name 'authlib*.jar' | head -1):$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
p() { echo "=== $1"; javap -p -cp "$CP" "$1" 2>&1 | grep -v 'lambda\$' | grep -E "${2:-.}" | head -${3:-80}; }
p net.minecraft.client.renderer.ItemInHandRenderer
unzip -l $J | grep -E 'SubmitNodeCollector|RenderTypes|CustomGeometry|ItemDisplayContext|CharacterEvent|DefaultPlayerSkin|PlayerSkin|SkinManager|CameraRenderState|LightTexture|OverlayTexture' | awk '{print $4}' | head -40
p net.minecraft.client.renderer.SubmitNodeCollector
for c in $(unzip -l $J | grep -E 'SubmitNodeCollector\$|OrderedSubmitNodeCollector' | awk '{print $4}' | sed 's/\.class$//;s#/#.#g'); do p "$c" "" 20; done
for c in $(unzip -l $J | grep -E '/RenderTypes.class|rendertype/RenderType.class' | awk '{print $4}' | sed 's/\.class$//;s#/#.#g'); do p "$c" "Identifier|static" 70; done
p com.mojang.blaze3d.vertex.VertexConsumer "" 40
p net.minecraft.client.renderer.texture.DynamicTexture
p net.minecraft.client.renderer.texture.AbstractTexture
p net.minecraft.client.gui.screens.Screen "charTyped|keyPressed|mouseClicked|mouseScrolled|mouseReleased|mouseDragged|renderBlurred|extract"
p net.minecraft.client.gui.components.events.ContainerEventHandler "charTyped|mouse|key"
for c in $(unzip -l $J | grep -E 'input/CharacterEvent.class|DefaultPlayerSkin.class|entity/player/PlayerSkin.class|state/level/CameraRenderState.class|ItemDisplayContext.class' | awk '{print $4}' | sed 's/\.class$//;s#/#.#g'); do p "$c" "" 40; done
p net.minecraft.client.KeyboardHandler "Clipboard"
p net.minecraft.client.Screenshot
p com.mojang.blaze3d.platform.NativeImage "public" 60
p com.mojang.authlib.GameProfile
p com.mojang.authlib.properties.PropertyMap "" 30
p com.mojang.authlib.properties.Property
p net.minecraft.client.renderer.LightTexture "FULL|static final"
p net.minecraft.client.renderer.texture.OverlayTexture "static"
p net.minecraft.client.resources.SkinManager "public"
p net.minecraft.client.player.AbstractClientPlayer "Skin|skin"
p net.minecraft.client.gui.screens.inventory.InventoryScreen "extract"
p net.minecraft.client.gui.GuiGraphicsExtractor "public" 120
echo "=== renderItemInHand code"
javap -c -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | sed -n '/private void renderItemInHand/,/^$/p' | grep -E 'invoke|getfield' | head -40
echo "=== renderArmWithItem code (start)"
javap -c -p -cp "$CP" net.minecraft.client.renderer.ItemInHandRenderer | sed -n '/void renderArmWithItem/,/^$/p' | grep -E 'invoke' | head -40
