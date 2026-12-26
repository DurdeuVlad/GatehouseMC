package com.gatehousemc.application.admin;

import com.gatehousemc.i18n.Messages;

/** The answer to a reload that worked, with any mistakes in the server's own texts. */
public final class ReloadResult {
    private ReloadResult() {}

    public static AdminCommandResult done() {
        StringBuilder text = new StringBuilder(Messages.get("command.reloaded"));
        for (String problem : Messages.problems()) text.append('\n').append(problem);
        return AdminCommandResult.success(text.toString());
    }
}
