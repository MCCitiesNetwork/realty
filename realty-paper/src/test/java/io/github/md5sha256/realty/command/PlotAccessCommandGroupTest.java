package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.access.PlotAccessEditor;
import io.github.md5sha256.realty.access.PlotAccessResolver;
import io.github.md5sha256.realty.api.ExecutorState;
import io.github.md5sha256.realty.auth.RegionRights;
import io.github.md5sha256.realty.localisation.ShippedMessages;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.component.CommandComponent;
import org.incendo.cloud.execution.ExecutionCoordinator;
import org.incendo.cloud.internal.CommandRegistrationHandler;
import org.incendo.cloud.paper.util.sender.Source;
import org.incendo.cloud.suggestion.SuggestionProvider;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

class PlotAccessCommandGroupTest {

    @Test
    void bothCommands_takeANameAndARegion_andNoFlag() {
        CommandManager<Source> manager = new CommandManager<>(ExecutionCoordinator.simpleCoordinator(),
                CommandRegistrationHandler.nullCommandRegistrationHandler()) {
            @Override
            public boolean hasPermission(@NotNull Source sender, @NotNull String permission) {
                return true;
            }
        };
        PlotAccessCommandGroup group = new PlotAccessCommandGroup(Mockito.mock(RegionRights.class),
                Mockito.mock(PlotAccessResolver.class), Mockito.mock(PlotAccessEditor.class),
                Mockito.mock(AccessNames.class), SuggestionProvider.noSuggestions(),
                Mockito.mock(ExecutorState.class), ShippedMessages.load());

        List<String> shapes = group.commands(manager.commandBuilder("realty")).stream()
                .map(command -> command.commandPermission().permissionString() + ": "
                        + String.join(" ", command.components().stream().map(CommandComponent::name).toList()))
                .toList();

        Assertions.assertEquals(List.of("realty.command.add: realty add name region",
                "realty.command.remove: realty remove name region"), shapes);
    }
}
