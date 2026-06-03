package com.plateforme.ai.util;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Réparation minimale de JSON Grok tronqué (limite max_tokens).
 */
public final class GrokJsonRepair {

    private static final Pattern JSON_BLOCK = Pattern.compile("```(?:json)?\\s*([\\s\\S]*?)```",
            Pattern.CASE_INSENSITIVE);

    private GrokJsonRepair() {
    }

    public static String extractJsonPayload(String raw) {
        if (raw == null) {
            return "";
        }
        Matcher m = JSON_BLOCK.matcher(raw);
        if (m.find()) {
            return m.group(1).trim();
        }
        int start = raw.indexOf('{');
        if (start >= 0) {
            return raw.substring(start).trim();
        }
        return raw.trim();
    }

    public static String repairIfTruncated(String json) {
        if (json == null || json.isBlank()) {
            return json;
        }
        String s = json.trim();
        if (isBalanced(s)) {
            return s;
        }

        s = removeIncompleteTrailingFields(s);
        if (!isBalanced(s)) {
            s = closeOpenBrackets(s);
        }
        return s;
    }

    private static String removeIncompleteTrailingFields(String s) {
        if (isBalanced(s)) {
            return s;
        }

        String[] trailingKeys = {
                "\"tools_resources\"",
                "\"transition_to_next\"",
                "\"intention\"",
                "\"capcut_effects\"",
                "\"effects\"",
                "\"audio_suggestions\"",
                "\"audio\""
        };

        for (String key : trailingKeys) {
            int idx = s.lastIndexOf(key);
            if (idx <= 0) {
                continue;
            }
            String candidate = s.substring(0, idx).trim();
            if (candidate.endsWith(",")) {
                candidate = candidate.substring(0, candidate.length() - 1).trim();
            }
            if (canClose(candidate)) {
                return closeOpenBrackets(candidate);
            }
        }

        if (hasUnclosedString(s)) {
            int lastColon = s.lastIndexOf(':');
            if (lastColon > 0) {
                String trimmed = s.substring(0, lastColon).trim();
                if (trimmed.endsWith(",")) {
                    trimmed = trimmed.substring(0, trimmed.length() - 1).trim();
                }
                if (canClose(trimmed)) {
                    return closeOpenBrackets(trimmed);
                }
            }
        }
        return s;
    }

    private static boolean canClose(String s) {
        if (s == null || s.isBlank()) {
            return false;
        }
        int openBraces = 0;
        int openBrackets = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (!inString) {
                switch (c) {
                    case '{' -> openBraces++;
                    case '}' -> openBraces--;
                    case '[' -> openBrackets++;
                    case ']' -> openBrackets--;
                    default -> { }
                }
            }
        }
        return !inString && openBraces >= 0 && openBrackets >= 0;
    }

    private static String closeOpenBrackets(String s) {
        Deque<Character> stack = new ArrayDeque<>();
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (!inString) {
                if (c == '{') {
                    stack.push('}');
                } else if (c == '[') {
                    stack.push(']');
                } else if (c == '}' || c == ']') {
                    if (!stack.isEmpty() && stack.peek() == c) {
                        stack.pop();
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder(s);
        if (inString) {
            sb.append('"');
        }
        while (!stack.isEmpty()) {
            sb.append(stack.pop());
        }
        return sb.toString();
    }

    private static boolean isBalanced(String s) {
        int openBraces = 0;
        int openBrackets = 0;
        boolean inString = false;
        boolean escaped = false;

        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (!inString) {
                switch (c) {
                    case '{' -> openBraces++;
                    case '}' -> openBraces--;
                    case '[' -> openBrackets++;
                    case ']' -> openBrackets--;
                    default -> { }
                }
            }
        }
        return !inString && openBraces == 0 && openBrackets == 0;
    }

    private static boolean hasUnclosedString(String s) {
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
            }
        }
        return inString;
    }
}
