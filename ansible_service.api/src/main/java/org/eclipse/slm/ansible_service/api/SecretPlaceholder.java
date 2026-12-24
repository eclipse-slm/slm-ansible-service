package org.eclipse.slm.ansible_service.api;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reference to a secret variable of the same job request inside a string value of its normal variables ({@code vars}).
 *
 * <p>Normal variables are stored with the job request, secret variables ({@code secretVars}) never are. A caller that
 * has to pass a document containing a secret (e.g. a compose file or a Kubernetes manifest) puts
 * {@link #of(String) the placeholder} of the secret variable in its place and the value in {@code secretVars}. The
 * ansible_service replaces the placeholder only when it writes the variables of the job container, so the playbook
 * receives the complete document, whatever contract version it was written for.
 *
 * <p>The placeholder {@code __slm_secret__<name>__} consists of word characters only, so it can stand unquoted in YAML
 * and in env files and is neither a Jinja nor a compose expression.
 */
public final class SecretPlaceholder {

    private static final String PREFIX = "__slm_secret__";
    private static final String SUFFIX = "__";

    /** Letters and digits, separated by single underscores: the end of the placeholder is unambiguous. */
    private static final String NAME = "[A-Za-z0-9]+(?:_[A-Za-z0-9]+)*";
    private static final Pattern NAME_PATTERN = Pattern.compile(NAME);
    private static final Pattern PLACEHOLDER = Pattern.compile(PREFIX + "(" + NAME + ")" + SUFFIX);

    private SecretPlaceholder() {
    }

    /**
     * @param secretVar name of an entry of {@code secretVars}: letters and digits, separated by single underscores
     * @return the placeholder for its value
     * @throws IllegalArgumentException if the name has another form
     */
    public static String of(String secretVar) {
        if (secretVar == null || !NAME_PATTERN.matcher(secretVar).matches()) {
            throw new IllegalArgumentException("The secret variable '" + secretVar + "' cannot be used in a placeholder: "
                    + "only letters and digits, separated by single underscores, are allowed");
        }
        return PREFIX + secretVar + SUFFIX;
    }

    /**
     * Replaces all placeholders in {@code text} in a single pass (placeholders inside a secret value are not resolved).
     *
     * @throws IllegalArgumentException naming the secret variable (never a value) if {@code secretVars} has no value
     *                                  for a placeholder
     */
    public static String resolve(String text, Map<String, String> secretVars) {
        if (text == null || !text.contains(PREFIX)) {
            return text;
        }
        return PLACEHOLDER.matcher(text).replaceAll(match -> {
            var value = secretVars == null ? null : secretVars.get(match.group(1));
            if (value == null) {
                throw new IllegalArgumentException("vars reference the secret variable '" + match.group(1)
                        + "', which is not part of secretVars");
            }
            return Matcher.quoteReplacement(value);
        });
    }
}
