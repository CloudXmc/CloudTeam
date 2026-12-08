package com.cloudxmc.cloudteam.service;

import com.cloudxmc.cloudteam.config.TeamNameRules;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TeamNameValidator {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final Pattern LEGACY_COLOR = Pattern.compile(
            "(?i)&(?:#[0-9a-f]{6}|[0-9a-fk-or])");
    private static final Pattern MINI_TAG = Pattern.compile("<([^<>]+)>");
    // 已有 MiniMessage 标签整体跳过，避免改写 gradient/color 参数内的 #RRGGBB。
    private static final Pattern BARE_RGB = Pattern.compile(
            "<[^<>]+>|(?<!&)(#[0-9a-fA-F]{6})");
    private static final Pattern PUNCTUATION = Pattern.compile("[\\p{P}\\p{S}\\s]+");

    private final TeamNameRules rules;

    public TeamNameValidator(TeamNameRules rules) {
        this.rules = rules;
    }

    public ValidationResult validate(String rawName) {
        synchronized (rules) {
            return validateLocked(rawName);
        }
    }

    /** 查询既有团队不受新敏感词/粗体限制影响，避免管理员无法管理旧团队。 */
    public String lookupKey(String rawName) {
        synchronized (rules) {
            String normalized = normalizeInput(rawName);
            return normalizeForComparison(sanitizeVisible(MINI_TAG.matcher(
                    LEGACY_COLOR.matcher(normalized).replaceAll("")).replaceAll("")));
        }
    }

    private ValidationResult validateLocked(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return new ValidationResult(false, Failure.TOO_SHORT, null, null, null,
                    String.valueOf(rules.minVisibleLength()));
        }
        String trimmed = normalizeInput(rawName);
        if (!rules.allowBold() && (Pattern.compile("(?i)&l").matcher(trimmed).find()
                || Pattern.compile("(?i)<\\s*/?\\s*(?:bold|b)(?=[:>\\s])").matcher(trimmed).find())) {
            return ValidationResult.failure(Failure.BOLD_NOT_ALLOWED);
        }
        TagCheck tagCheck = validateTags(trimmed);
        if (!tagCheck.valid()) {
            return ValidationResult.failure(Failure.INVALID_FORMAT);
        }
        try {
            MINI_MESSAGE.deserialize(trimmed);
        } catch (RuntimeException exception) {
            return ValidationResult.failure(Failure.INVALID_FORMAT);
        }
        String withoutColors = LEGACY_COLOR.matcher(trimmed).replaceAll("");
        String plain = MINI_TAG.matcher(withoutColors).replaceAll("");
        plain = sanitizeVisible(plain);
        if (plain.isBlank()) {
            return new ValidationResult(false, Failure.TOO_SHORT, null, null, plain,
                    String.valueOf(rules.minVisibleLength()));
        }
        for (char blocked : rules.blockedCharacters()) {
            if (plain.indexOf(blocked) >= 0) {
                return new ValidationResult(
                        false, Failure.BLOCKED_CHARACTER, null, null, plain,
                        String.valueOf(blocked));
            }
        }
        int visibleLength = plain.codePointCount(0, plain.length());
        if (visibleLength < rules.minVisibleLength()) {
            return new ValidationResult(false, Failure.TOO_SHORT, null, null, plain,
                    String.valueOf(rules.minVisibleLength()));
        }
        if (visibleLength > rules.maxVisibleLength()) {
            return new ValidationResult(false, Failure.TOO_LONG, null, null, plain,
                    String.valueOf(rules.maxVisibleLength()));
        }
        if (rules.bannedWordEnabled() && containsBannedWord(plain)) {
            return ValidationResult.failure(Failure.BANNED_WORD);
        }

        String display = normalizeDisplay(trimmed);
        String normalizedKey = normalizeForComparison(plain);
        return new ValidationResult(true, Failure.NONE, display, normalizedKey, plain, null);
    }

    private TagCheck validateTags(String input) {
        Matcher matcher = MINI_TAG.matcher(input);
        boolean hasTags = false;
        while (matcher.find()) {
            hasTags = true;
            String content = matcher.group(1).trim();
            boolean closing = content.startsWith("/");
            if (closing) content = content.substring(1).trim();
            if (content.startsWith("#")) {
                if (!content.matches("#[0-9a-fA-F]{6}")) return TagCheck.INVALID;
                continue;
            }
            String tagName = content.split(":", 2)[0].toLowerCase(Locale.ROOT);
            if (!rules.allowedTags().contains(tagName)
                    && NamedTextColor.NAMES.value(tagName) == null) {
                return TagCheck.INVALID;
            }
            if (!closing && ("color".equals(tagName) || "colour".equals(tagName))) {
                String argument = content.contains(":")
                        ? content.substring(content.indexOf(':') + 1) : "";
                if (!validColor(argument)) return TagCheck.INVALID;
            }
            if (!closing && "gradient".equals(tagName)) {
                String[] colors = content.split(":");
                if (colors.length < 3) return TagCheck.INVALID;
                for (int index = 1; index < colors.length; index++) {
                    if (!validColor(colors[index])) return TagCheck.INVALID;
                }
            }
        }
        if (LEGACY_COLOR.matcher(input).results()
                .anyMatch(result -> result.group().equalsIgnoreCase("&k"))) {
            return TagCheck.INVALID;
        }
        if (!rules.allowColorCodes()
                && (hasTags || LEGACY_COLOR.matcher(input).find())) {
            return TagCheck.INVALID;
        }
        return TagCheck.VALID;
    }

    private boolean validColor(String value) {
        String color = value == null ? "" : value.trim();
        return color.matches("#[0-9a-fA-F]{6}")
                || NamedTextColor.NAMES.value(color.toLowerCase(Locale.ROOT)) != null;
    }

    /** 聊天输入的裸 RGB 先转为安全颜色标签，再统一验证长度、敏感词及唯一键。 */
    private String normalizeInput(String raw) {
        String normalized = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC);
        Matcher matcher = BARE_RGB.matcher(normalized);
        StringBuilder result = new StringBuilder(normalized.length());
        while (matcher.find()) {
            String color = matcher.group(1);
            matcher.appendReplacement(result, Matcher.quoteReplacement(
                    color == null ? matcher.group() : "<" + color.toLowerCase(Locale.ROOT) + ">"));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private String sanitizeVisible(String value) {
        String normalized = Normalizer.normalize(value, Normalizer.Form.NFKC);
        StringBuilder builder = new StringBuilder(normalized.length());
        normalized.codePoints()
                .filter(codePoint -> {
                    int type = Character.getType(codePoint);
                    return type != Character.CONTROL
                            && type != Character.FORMAT
                            && type != Character.SURROGATE;
                })
                .forEach(builder::appendCodePoint);
        String collapsed = builder.toString().trim()
                .replaceAll("\\s+", " ");
        return collapsed;
    }

    private String normalizeDisplay(String raw) {
        String normalized = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC);
        Matcher matcher = LEGACY_COLOR.matcher(normalized);
        StringBuilder builder = new StringBuilder(normalized.length() + 32);
        while (matcher.find()) {
            String code = matcher.group().substring(1).toLowerCase(Locale.ROOT);
            String replacement = switch (code) {
                case "0" -> "<black>";
                case "1" -> "<dark_blue>";
                case "2" -> "<dark_green>";
                case "3" -> "<dark_aqua>";
                case "4" -> "<dark_red>";
                case "5" -> "<dark_purple>";
                case "6" -> "<gold>";
                case "7" -> "<gray>";
                case "8" -> "<dark_gray>";
                case "9" -> "<blue>";
                case "a" -> "<green>";
                case "b" -> "<aqua>";
                case "c" -> "<red>";
                case "d" -> "<light_purple>";
                case "e" -> "<yellow>";
                case "f" -> "<white>";
                case "l" -> "<bold>";
                case "m" -> "<strikethrough>";
                case "n" -> "<underlined>";
                case "o" -> "<italic>";
                case "r" -> "<reset>";
                default -> null;
            };
            if (code.startsWith("#")) {
                replacement = "<#" + code.substring(1) + ">";
            }
            matcher.appendReplacement(builder,
                    Matcher.quoteReplacement(replacement == null ? matcher.group() : replacement));
        }
        matcher.appendTail(builder);
        return builder.toString().trim();
    }

    private String normalizeForComparison(String plain) {
        String normalized = Normalizer.normalize(plain, Normalizer.Form.NFKC)
                .replaceAll("\\s+", " ")
                .trim();
        return rules.ignoreCase() ? normalized.toLowerCase(Locale.ROOT) : normalized;
    }

    private boolean containsBannedWord(String plain) {
        String comparable = plain;
        if (rules.removeSpacesWhenChecking()) comparable = comparable.replaceAll("\\s+", "");
        if (rules.removePunctuationWhenChecking()) {
            comparable = PUNCTUATION.matcher(comparable).replaceAll("");
        }
        comparable = comparable.toLowerCase(Locale.ROOT);
        for (String word : rules.bannedWords()) {
            String banned = normalizeBanned(word);
            if (!banned.isEmpty() && comparable.contains(banned)) return true;
        }
        for (String patternText : rules.bannedPatterns()) {
            if (patternText == null || patternText.isBlank()) continue;
            try {
                Pattern pattern = Pattern.compile(patternText,
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                if (pattern.matcher(plain).find()) return true;
            } catch (RuntimeException ignored) {
                // 无效正则由配置管理员修正，不阻塞其他合法名称。
            }
        }
        return false;
    }

    private String normalizeBanned(String word) {
        String normalized = Normalizer.normalize(word, Normalizer.Form.NFKC);
        if (rules.removeSpacesWhenChecking()) normalized = normalized.replaceAll("\\s+", "");
        if (rules.removePunctuationWhenChecking()) {
            normalized = PUNCTUATION.matcher(normalized).replaceAll("");
        }
        return normalized.toLowerCase(Locale.ROOT);
    }

    public enum Failure {
        NONE,
        TOO_SHORT,
        TOO_LONG,
        BLOCKED_CHARACTER,
        INVALID_FORMAT,
        BANNED_WORD,
        BOLD_NOT_ALLOWED
    }

    public record ValidationResult(
            boolean valid,
            Failure failure,
            String displayName,
            String nameKey,
            String plainText,
            String detail
    ) {
        public static ValidationResult failure(Failure failure) {
            return new ValidationResult(false, failure, null, null, null, null);
        }
    }

    private enum TagCheck {
        VALID,
        INVALID;

        private boolean valid() {
            return this == VALID;
        }
    }
}
