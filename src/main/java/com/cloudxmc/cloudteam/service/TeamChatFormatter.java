package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

import java.util.Map;

/**
 * 统一生成团队聊天组件。
 *
 * <p>队名允许使用已通过白名单校验的颜色标签；玩家名和正文始终按纯文本转义。</p>
 */
public final class TeamChatFormatter {

    private final MessageService messages;
    private final TeamNameValidator nameValidator;

    public TeamChatFormatter(
            MessageService messages,
            TeamNameValidator nameValidator
    ) {
        this.messages = messages;
        this.nameValidator = nameValidator;
    }

    public Component format(String teamName, String playerName, String message) {
        return format("team.chat-format", teamName, playerName, message);
    }

    public Component formatSpy(String teamName, String playerName, String message) {
        return format("team-chat.spy-format", teamName, playerName, message);
    }

    private Component format(String key, String teamName, String playerName, String message) {
        TeamNameValidator.ValidationResult validated =
                nameValidator.validate(teamName);
        String safeTeamName = validated.valid()
                ? validated.displayName()
                : MiniMessage.miniMessage().escapeTags(teamName);
        return MiniMessage.miniMessage().deserialize(
                messages.plain(key, Map.of(
                        "team", safeTeamName,
                        "player", MiniMessage.miniMessage().escapeTags(playerName),
                        "message", MiniMessage.miniMessage().escapeTags(message))));
    }
}
