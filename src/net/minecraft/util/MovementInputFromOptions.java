package net.minecraft.util;

import net.minecraft.client.settings.GameSettings;

public class MovementInputFromOptions extends MovementInput
{
    private final GameSettings gameSettings;

    public MovementInputFromOptions(GameSettings gameSettingsIn)
    {
        this.gameSettings = gameSettingsIn;
    }

    public void updatePlayerMoveState()
    {
        this.moveStrafe = 0.0F;
        this.moveForward = 0.0F;

        if (this.gameSettings.keyBindForward.isKeyDown())
        {
            ++this.moveForward;
        }

        if (this.gameSettings.keyBindBack.isKeyDown())
        {
            --this.moveForward;
        }

        if (this.gameSettings.keyBindLeft.isKeyDown())
        {
            ++this.moveStrafe;
        }

        if (this.gameSettings.keyBindRight.isKeyDown())
        {
            --this.moveStrafe;
        }

        this.jump = this.gameSettings.keyBindJump.isKeyDown();
        this.sneak = this.gameSettings.keyBindSneak.isKeyDown();
        dev.elysia.client.event.events.MoveInputEvent floraMoveInput = new dev.elysia.client.event.events.MoveInputEvent(this.moveForward, this.moveStrafe, this.jump, this.sneak, 0.3F);
        dev.elysia.client.ElysiaClient.INSTANCE.getEventManager().post(floraMoveInput);
        this.jump = floraMoveInput.isJump();
        this.sneak = floraMoveInput.isSneak();
        this.moveForward = floraMoveInput.getMoveForward();
        this.moveStrafe = floraMoveInput.getMoveStrafe();

        if (this.sneak)
        {
            float floraMultiplier = floraMoveInput.getSneakSlowDownMultiplier();
            this.moveStrafe = (float)((double)this.moveStrafe * floraMultiplier);
            this.moveForward = (float)((double)this.moveForward * floraMultiplier);
        }
    }
}
