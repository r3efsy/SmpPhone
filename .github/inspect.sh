#!/bin/bash
J=~/.gradle/caches/fabric-loom/26.2/minecraft-client.jar
CP=$J:$(find ~/.gradle/caches -name 'authlib*.jar' | head -1):$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
p() { echo "=== $1"; javap -p -cp "$CP" "$1" 2>&1 | grep -v 'lambda\$' | grep -E "${2:-.}" | head -${3:-80}; }
p net.minecraft.client.renderer.ItemInHandRenderer "\(" 60
echo "=== submitArmWithItem code"
javap -c -p -cp "$CP" net.minecraft.client.renderer.ItemInHandRenderer | awk '/void submitArmWithItem/,/^$/' | grep -E 'invoke' | head -60
echo "=== submitHandsWithItems code"
javap -c -p -cp "$CP" net.minecraft.client.renderer.ItemInHandRenderer | awk '/void submitHandsWithItems/,/^$/' | grep -E 'invoke' | head -40
p net.minecraft.client.renderer.texture.AbstractTexture "" 30
for c in $(unzip -l $J | grep -E 'SamplerCache.class|GpuSampler.class|FilterMode.class|AddressMode.class' | awk '{print $4}' | sed 's/\.class$//;s#/#.#g'); do p "$c" "" 30; done
p com.mojang.blaze3d.systems.RenderSystem "Sampler|sampler" 20
p net.minecraft.client.renderer.entity.ItemRenderer "public" 30
p net.minecraft.client.renderer.item.ItemModelResolver "public" 20
p net.minecraft.client.renderer.item.ItemStackRenderState "public" 30
p net.minecraft.server.packs.resources.ResourceProvider "" 20
p net.minecraft.server.packs.resources.Resource "open"
p net.minecraft.core.ClientAsset\$Texture "" 10
p net.minecraft.client.MouseHandler "public" 30
p net.minecraft.client.gui.GuiGraphicsExtractor "blit|entity|submitEntity" 40
