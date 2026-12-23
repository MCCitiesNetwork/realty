package io.github.md5sha256.realty.command;

import io.github.md5sha256.realty.access.AccessNames;
import io.github.md5sha256.realty.access.AccessTarget;
import io.github.md5sha256.realty.access.PlotAccessEditor;
import io.github.md5sha256.realty.api.AccountKind;
import io.github.md5sha256.realty.localisation.MessageContainer;
import io.github.md5sha256.realty.localisation.MessageKeys;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.jetbrains.annotations.NotNull;

/**
 * What {@code /realty add} and {@code /realty remove} answer. {@code bus:Acme} names a firm's account
 * in other commands and its staff here, so each reply spells out who it was. Names come from Business
 * and Treasury, so build a reply on the database executor.
 */
final class PlotAccessReplies {

    /** The success messages of one command, by what it acted on. */
    private record Successes(@NotNull String player, @NotNull String group, @NotNull String staff,
                             @NotNull String role, @NotNull String government) {}

    private static final Successes ADDED = new Successes(MessageKeys.ADD_SUCCESS, MessageKeys.ADD_SUCCESS_GROUP,
            MessageKeys.ADD_SUCCESS_STAFF, MessageKeys.ADD_SUCCESS_ROLE, MessageKeys.ADD_SUCCESS_GOVERNMENT);
    private static final Successes REMOVED = new Successes(MessageKeys.REMOVE_SUCCESS,
            MessageKeys.REMOVE_SUCCESS_GROUP, MessageKeys.REMOVE_SUCCESS_STAFF, MessageKeys.REMOVE_SUCCESS_ROLE,
            MessageKeys.REMOVE_SUCCESS_GOVERNMENT);

    private final MessageContainer messages;
    private final AccessNames names;

    PlotAccessReplies(@NotNull MessageContainer messages, @NotNull AccessNames names) {
        this.messages = messages;
        this.names = names;
    }

    @NotNull Component added(@NotNull PlotAccessEditor.AddResult result, @NotNull AccessTarget target,
                             @NotNull String regionId) {
        return switch (result) {
            case PlotAccessEditor.AddResult.Added _ -> success(ADDED, target, regionId);
            case PlotAccessEditor.AddResult.AlreadyAdded _ -> about(MessageKeys.ADD_ALREADY_ADDED, target, regionId);
            case PlotAccessEditor.AddResult.NotRegistered _ ->
                    this.messages.messageFor(MessageKeys.ADD_NOT_REGISTERED, Placeholder.unparsed("region", regionId));
            case PlotAccessEditor.AddResult.NotAllowed _ -> this.messages.messageFor(MessageKeys.ADD_NO_PERMISSION);
        };
    }

    @NotNull Component removed(@NotNull PlotAccessEditor.RemoveResult result, @NotNull AccessTarget target,
                               @NotNull String regionId) {
        return switch (result) {
            case PlotAccessEditor.RemoveResult.Removed _ -> success(REMOVED, target, regionId);
            case PlotAccessEditor.RemoveResult.RemovedUnconfirmed _ ->
                    about(MessageKeys.REMOVE_UNCONFIRMED, target, regionId);
            case PlotAccessEditor.RemoveResult.NotAllowed _ ->
                    this.messages.messageFor(MessageKeys.REMOVE_NO_PERMISSION);
            case PlotAccessEditor.RemoveResult.NotFound _ -> about(MessageKeys.REMOVE_NOT_FOUND, target, regionId);
            case PlotAccessEditor.RemoveResult.HeldThroughEntry held ->
                    this.messages.messageFor(MessageKeys.REMOVE_HELD_THROUGH_ENTRY,
                            Placeholder.unparsed("player", this.names.typed(target)),
                            Placeholder.unparsed("entry", this.names.typed(held.entry())));
        };
    }

    private @NotNull Component about(@NotNull String key, @NotNull AccessTarget target, @NotNull String regionId) {
        return this.messages.messageFor(key, Placeholder.unparsed("target", this.names.typed(target)),
                Placeholder.unparsed("region", regionId));
    }

    private @NotNull Component success(@NotNull Successes keys, @NotNull AccessTarget target,
                                       @NotNull String regionId) {
        var region = Placeholder.unparsed("region", regionId);
        return switch (target) {
            case AccessTarget.Player player ->
                    this.messages.messageFor(keys.player(), Placeholder.unparsed("target", player.name()), region);
            case AccessTarget.Group group ->
                    this.messages.messageFor(keys.group(), Placeholder.unparsed("group", group.name()), region);
            case AccessTarget.Entry entry when entry.account().kind() != AccountKind.BUSINESS ->
                    this.messages.messageFor(keys.government(), Placeholder.unparsed("account", entry.shown()), region);
            case AccessTarget.Entry entry when entry.role().isEmpty() ->
                    this.messages.messageFor(keys.staff(), Placeholder.unparsed("firm", entry.shown()), region);
            case AccessTarget.Entry entry -> this.messages.messageFor(keys.role(),
                    Placeholder.unparsed("firm", entry.shown()), Placeholder.unparsed("role", entry.role()), region);
            case AccessTarget.Refused refused -> throw new IllegalArgumentException(refused.refusal().describe());
        };
    }
}
