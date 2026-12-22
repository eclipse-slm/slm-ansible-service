package org.eclipse.slm.ansible_service.service.app.workspace;

import java.util.regex.Pattern;

/**
 * Which strings get Ansible's {@code !unsafe} tag. ansible-core 2.19 and newer determine the type of a tagged scalar
 * again and ignore its quotes: {@code !unsafe "no"} is {@code false}, {@code !unsafe "0123"} the number 83 and
 * {@code !unsafe ""} null. Without the tag a quoted scalar is a string in every version. Tagging the enclosing mapping
 * instead is no alternative: ansible-core 2.16 loses nested mappings then.
 *
 * <p>Such strings (YAML 1.1 numbers, booleans, null, timestamps, merge and value keys) consist only of the characters
 * below. They cannot be a template, because every Jinja delimiter and the {@code #jinja2:} header need another one.
 */
final class UnsafeStrings {

    private static final Pattern MAYBE_NO_YAML_STRING = Pattern.compile("[A-Za-z0-9_+\\-.:~<= \\t]*|[!&*]");

    private UnsafeStrings() {
    }

    /** Whether the string has to be tagged; if not, it has to be written as quoted scalar without a tag. */
    static boolean needsTag(String value) {
        return !MAYBE_NO_YAML_STRING.matcher(value).matches();
    }
}
