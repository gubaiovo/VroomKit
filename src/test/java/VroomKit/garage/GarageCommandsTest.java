package VroomKit.garage;

import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.arguments.SerializableArgument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GarageCommandsTest {
    @Test
    void allGarageArgumentsCanBeSentToTheClient() {
        assertTrue(checkArguments(GarageCommands.create().build()) > 0);
    }

    // Minecraft 26.4 checks the argument wrappers when preparing a world's suggestion tree.
    private static int checkArguments(CommandNode<?> node) {
        int count = 0;
        if (node instanceof ArgumentCommandNode<?, ?> argument) {
            SerializableArgument.castOrThrow(argument.getType());
            count++;
        }
        for (var child : node.getChildren()) count += checkArguments(child);
        return count;
    }
}
