package org.geolatte.geom.codec;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

class SimpleTokenizer {

    final public static char openListChar = '(';
    final public static char closeListChar = ')';
    final public static char elementSeparator = ',';

    final private CharSequence input;

    private int currentPos = 0;


    public SimpleTokenizer(String input) {
        this.input = input;
    }

    public void resetTo(int newPos) {
        if (currentPos < newPos) {
            throw new IllegalStateException("Trying to reset to a position beyond current position");
        }
        currentPos = newPos;
    }

    public void back(int numPos) {
        if (currentPos < numPos) {
            throw new IllegalStateException("Trying to return beyond start of input");
        }
        currentPos -= numPos;
    }

    public int currentPos() {
        return currentPos;
    }

    public String input() {
        return this.input.toString();
    }

    public void skipWhitespace() {
        while (!endOfInput() && Character.isWhitespace(currentChar())) {
            currentPos++;
        }
    }

    private boolean endOfInput() {
        return currentPos >= input.length();
    }

    public boolean hasMoreInput() {
        skipWhitespace();
        return !endOfInput();
    }

    public double readNumber() {
        skipWhitespace();

        StringBuilder stb = new StringBuilder();
        char c = currentChar();
        if (c == '-') {
            stb.append(c);
            nextChar();
        }
        readDigits(stb);
        if (!endOfInput() && currentChar() == '.') {
            stb.append(currentChar());
            nextChar();
            readDigits(stb);
        }
        try {
            return Double.parseDouble(stb.toString());
        } catch (NumberFormatException ex) {
            throw new WktDecodeException("Expected double", ex);
        }
    }

    private void readDigits(StringBuilder stb) {
        if (!endOfInput() && !Character.isDigit(currentChar())) {
            nextChar();
        }
        while (!endOfInput() && Character.isDigit(currentChar())) {
            stb.append(currentChar());
            nextChar();
        }
    }


    public String readLiteralText() {
        skipWhitespace();
        if (currentChar() != '"') throw new WktDecodeException("Expected quote character");
        StringBuilder builder = new StringBuilder();
        nextChar();
        while (currentChar() != '"') {
            builder.append(currentChar());
            nextChar();
            if (endOfInput()) {
                throw new WktDecodeException("Literal text is not terminated");
            }
        }
        nextChar();
        return builder.toString();
    }

    public String readText() {
        if (hasMoreInput() && !Character.isLetterOrDigit(currentChar()))
            throw new WktDecodeException("Expected a letter or digit");
        StringBuilder builder = new StringBuilder();
        while (!endOfInput() && Character.isLetterOrDigit(currentChar())) {
            builder.append(currentChar());
            nextChar();
        }

        return builder.toString();
    }

    public char currentChar() {
        try {
            return input.charAt(currentPos);
        } catch (StringIndexOutOfBoundsException e) {
            throw new WktDecodeException("Unexpected end of input at position " + currentPos);
        }
    }

    public boolean matchesChar(char c, boolean skipWhitespace) {
        if (skipWhitespace) {
            skipWhitespace();
        }
        if (currentChar() == c) {
            nextChar();
            return true;
        }
        return false;
    }

    public boolean matchPattern(Pattern pattern) {
        skipWhitespace();
        Matcher m = pattern.matcher(input);
        m.region(currentPos, input.length());
        if (m.lookingAt()) {
            currentPos = m.end();
            return true;
        }
        return false;
    }

    public Optional<String> extractGroupFromPattern(Pattern pattern, int group) {
        skipWhitespace();
        Matcher m = pattern.matcher(input);
        m.region(currentPos, input.length());
        if (m.lookingAt()) {
            try {
                currentPos = m.end();
                return Optional.of(m.group(group));
            } catch (IndexOutOfBoundsException t) {
                throw new WktDecodeException("Attempted to extract non-existent capture group");
            }
        } else {
            return Optional.empty();
        }
    }


    public Optional<Character> matchesOneOf(char... choices) {
        skipWhitespace();
        for (char c : choices) {
            if (currentChar() == c) {
                nextChar();
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }


    public boolean matchesOpenList() {
        return matchesChar(openListChar, true);
    }

    public boolean matchesCloseList() {
        return matchesChar(closeListChar, true);
    }

    public boolean matchElementSeparator() {
        return matchesChar(elementSeparator, true);
    }

    /** Reads one decimal literal, including its optional sign and exponent. */
    protected double fastReadNumber() {
        skipWhitespace();
        int start = currentPos;
        while (!endOfInput()) {
            char c = currentChar();
            if (!(c >= '0' && c <= '9' || c == '.' || c == '-' || c == '+' || c == 'e' || c == 'E')) break;
            nextChar();
        }
        try {
            return Double.parseDouble(input.subSequence(start, currentPos).toString());
        } catch (NumberFormatException ex) {
            throw new WktDecodeException("Invalid coordinate at position " + start, ex);
        }
    }

    private void nextChar() {
        currentPos++;
    }


}
