package com.cloudxmc.cloudteam.config;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public final class TeamNameRules {

    private final JavaPlugin plugin;
    private int minVisibleLength;
    private int maxVisibleLength;
    private boolean allowColorCodes;
    private boolean allowBold;
    private boolean ignoreCase;
    private boolean bannedWordEnabled;
    private boolean removeSpacesWhenChecking;
    private boolean removePunctuationWhenChecking;
    private Set<Character> blockedCharacters;
    private Set<String> allowedTags;
    private List<String> bannedWords;
    private List<String> bannedPatterns;

    public TeamNameRules(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        YamlConfiguration config = ConfigDefaults.load(plugin, "config/team-name-rules.yml");
        apply(config);
    }

    public synchronized void apply(YamlConfiguration config) {
        minVisibleLength = Math.max(1, config.getInt("team-name.min-visible-length", 2));
        maxVisibleLength = Math.max(minVisibleLength,
                config.getInt("team-name.max-visible-length", 6));
        allowColorCodes = config.getBoolean("team-name.allow-color-codes", true);
        allowBold = config.getBoolean("team-name.allow-bold", false);
        ignoreCase = config.getBoolean("team-name.uniqueness.ignore-case", true);
        bannedWordEnabled = config.getBoolean("team-name.banned-word.enabled", true);
        removeSpacesWhenChecking = config.getBoolean(
                "team-name.banned-word.remove-spaces-when-checking", true);
        removePunctuationWhenChecking = config.getBoolean(
                "team-name.banned-word.remove-punctuation-when-checking", true);
        blockedCharacters = config.getStringList("team-name.blocked-characters").stream()
                .filter(value -> !value.isEmpty())
                .map(value -> value.charAt(0))
                .collect(Collectors.toUnmodifiableSet());
        allowedTags = config.getStringList("team-name.allowed-mini-message-tags").stream()
                .map(value -> value.toLowerCase(java.util.Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        bannedWords = List.copyOf(config.getStringList("team-name.banned-word.words"));
        bannedPatterns = List.copyOf(config.getStringList("team-name.banned-word.patterns"));
    }

    public int minVisibleLength() {
        return minVisibleLength;
    }

    public boolean allowBold() { return allowBold; }

    public int maxVisibleLength() {
        return maxVisibleLength;
    }

    public boolean allowColorCodes() {
        return allowColorCodes;
    }

    public boolean ignoreCase() {
        return ignoreCase;
    }

    public boolean bannedWordEnabled() {
        return bannedWordEnabled;
    }

    public boolean removeSpacesWhenChecking() {
        return removeSpacesWhenChecking;
    }

    public boolean removePunctuationWhenChecking() {
        return removePunctuationWhenChecking;
    }

    public Set<Character> blockedCharacters() {
        return blockedCharacters;
    }

    public Set<String> allowedTags() {
        return allowedTags;
    }

    public List<String> bannedWords() {
        return bannedWords;
    }

    public List<String> bannedPatterns() {
        return bannedPatterns;
    }
}
