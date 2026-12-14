#!/bin/bash
J=$(ls ~/.gradle/caches/fabric-loom/26.2/minecraft-client*.jar | head -1)
CP=$J:$(find ~/.gradle/caches -name 'joml*.jar' | head -1)
for c in net.minecraft.client.renderer.entity.state.EntityRenderState net.minecraft.client.renderer.entity.state.LivingEntityRenderState net.minecraft.client.renderer.entity.state.HumanoidRenderState net.minecraft.client.renderer.entity.state.AvatarRenderState net.minecraft.client.model.HumanoidModel net.minecraft.client.model.player.PlayerModel net.minecraft.client.model.PlayerModel net.minecraft.client.renderer.entity.player.AvatarRenderer; do echo "=== $c"; javap -p -cp "$CP" $c 2>&1 | grep -v 'lambda\$' | head -70; done
echo "=== HumanoidModel.setupAnim code"; javap -c -p -cp "$CP" net.minecraft.client.model.HumanoidModel | awk '/void setupAnim\(/,/^$/' | grep -E 'invoke|getfield|void setupAnim' | head -40
echo "=== AvatarRenderer extract"; javap -c -p -cp "$CP" net.minecraft.client.renderer.entity.player.AvatarRenderer | awk '/extractRenderState\(/,/^$/' | grep -E 'putfield|extractRenderState' | head -60
