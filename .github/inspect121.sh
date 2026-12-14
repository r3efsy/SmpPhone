#!/bin/bash
# Finds the Mojang-mapped 1.21.11 client jar and prints the signatures Mars Phone needs.
J=""
for j in $(find ~/.gradle/caches .gradle -name '*.jar' 2>/dev/null | grep -i -E 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q 'net/minecraft/client/renderer/ItemInHandRenderer.class'; then
    if javap -p -cp "$j" net.minecraft.client.renderer.ItemInHandRenderer 2>/dev/null | grep -q 'ArmWithItem'; then J=$j; break; fi
  fi
done
echo "JAR=$J"
CP=$J:$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
p() { echo "=== $1"; javap -p -cp "$CP" "$1" 2>&1 | grep -v 'lambda\$' | grep -E "${2:-.}" | head -${3:-60}; }
p net.minecraft.client.renderer.ItemInHandRenderer "\(" 40
p net.minecraft.client.renderer.GameRenderer "ItemInHand|renderLevel" 10
echo "=== renderItemInHand code"; javap -c -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | awk '/void renderItemInHand/,/^$/' | grep -E 'invoke|getfield' | head -30
unzip -l $J | grep -E 'CameraRenderState|SamplerCache|FilterMode|/RenderType.class|RenderTypes.class|SubmitNodeCollector.class' | awk '{print $4}'
p net.minecraft.client.renderer.RenderType "static.*(entityCutout|text|entityTranslucent)\(" 20
p net.minecraft.client.renderer.texture.AbstractTexture "" 20
p com.mojang.blaze3d.systems.RenderSystem "Sampler" 5
p net.minecraft.client.renderer.state.CameraRenderState "" 20
p net.minecraft.client.renderer.SubmitNodeCollector "Custom" 5
