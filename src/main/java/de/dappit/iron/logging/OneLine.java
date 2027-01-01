// SPDX-License-Identifier: Apache-2.0
// Copyright (c) Dapp-IT Solutions GmbH in der Gründung

package de.dappit.iron.logging;

import java.util.regex.Pattern;

/** A value from outside as one line of the log: each sign that ends a line, steers a terminal or is not seen becomes another one. */
final class OneLine {

    private static final Pattern UNSEEN = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");

    private OneLine() {
    }

    static String of(String value, String instead) {
        return UNSEEN.matcher(value).replaceAll(instead);
    }
}
