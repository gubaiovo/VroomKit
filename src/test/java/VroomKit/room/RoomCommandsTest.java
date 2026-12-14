package VroomKit.room;

import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.arguments.SerializableArgument;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RoomCommandsTest {
    @Test
    void everyCourseCanBeSelectedFromTheSynchronizedRoomCommands() {
        var command = RoomCommands.runCommand().build();
        var run = command.getChild("origin");
        assertNotNull(run.getCommand());
        for (var course : DriveCourse.PRESETS) {
            assertNotNull(run.getChild(course.id()).getCommand());
        }
        assertNotNull(run.getChild("custom").getChild("sequence").getCommand());
        assertEquals(2, checkArguments(command));
    }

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
