#!/bin/bash
J=$(ls ~/.gradle/caches/fabric-loom/26.2/minecraft-client*.jar | head -1)
ls ~/.gradle/caches/fabric-loom/26.2/
CP=$J:$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
echo "=== GameRenderer"; javap -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | grep -v 'lambda\$'
echo "=== GameRenderer.render code"; javap -c -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | awk '/ void render\(/,/^$/' | grep -E 'invoke|getfield|putfield|Method|Field' | head -120
echo "=== GameRenderer.renderLevel code"; javap -c -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | awk '/ void renderLevel\(/,/^$/' | grep -E 'invoke|getfield|putfield' | head -150
echo "=== GameRenderer.extract code"; javap -c -p -cp "$CP" net.minecraft.client.renderer.GameRenderer | awk '/ void extract/,/^$/' | grep -E 'invoke|getfield|putfield|void extract' | head -120
echo "=== Camera"; javap -p -cp "$CP" net.minecraft.client.Camera | grep -v 'lambda\$'
echo "=== LevelRenderer"; javap -p -cp "$CP" net.minecraft.client.renderer.LevelRenderer | grep -v 'lambda\$' | head -120
echo "=== RenderTarget"; javap -p -cp "$CP" com.mojang.blaze3d.pipeline.RenderTarget
echo "=== MainTarget"; javap -p -cp "$CP" com.mojang.blaze3d.pipeline.MainTarget
echo "=== TextureTarget"; javap -p -cp "$CP" com.mojang.blaze3d.pipeline.TextureTarget
echo "=== Options cam"; javap -p -cp "$CP" net.minecraft.client.Options | grep -i camera
echo "=== DeltaTracker"; javap -p -cp "$CP" net.minecraft.client.DeltaTracker
echo "=== LevelRenderState"; javap -p -cp "$CP" net.minecraft.client.renderer.state.level.LevelRenderState 2>&1 | head -40
