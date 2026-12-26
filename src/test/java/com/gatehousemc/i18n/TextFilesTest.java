package com.gatehousemc.i18n;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TextFilesTest {
    @TempDir Path dir;

    @AfterEach
    void restore() {
        Messages.load("en_us");
    }

    @Test
    void aServerRewordsOneLineAndKeepsTheRest() throws Exception {
        Messages.load(dir, "de_de");
        String deny = Messages.get("button.deny");
        change("de_de", "{ \"button.approve\": \"Rein mit dir\" }");
        Messages.load(dir, "de_de");

        assertEquals("Rein mit dir", Messages.get("button.approve"));
        assertEquals(deny, Messages.get("button.deny"));
        assertEquals(java.util.List.of(), Messages.problems());
    }

    @Test
    void theFirstStartWritesACopyOfEveryText() throws Exception {
        Messages.load(dir, "en_us");
        var copy = JsonParser.parseString(Files.readString(dir.resolve("lang/defaults/en_us.json"))).getAsJsonObject();
        for (String key : Messages.keys()) assertEquals(Messages.get(key), copy.get(key).getAsString());
        assertTrue(Files.isRegularFile(dir.resolve("lang/en_us.json")));
        assertEquals(java.util.Map.of(), Messages.changes());
    }

    @Test
    void anUpdateRefreshesTheCopyButNotTheOwnFile() throws Exception {
        change("en_us", "{ \"button.approve\": \"Yes\" }");
        Files.createDirectories(dir.resolve("lang/defaults"));
        Files.writeString(dir.resolve("lang/defaults/en_us.json"), "old");
        Messages.load(dir, "en_us");
        assertTrue(Files.readString(dir.resolve("lang/defaults/en_us.json")).contains("\"button.approve\": \"Approve\""));
        assertEquals("{ \"button.approve\": \"Yes\" }", Files.readString(dir.resolve("lang/en_us.json")));
    }

    @Test
    void aBrokenFileIsReportedAndTheOriginalTextsStay() throws Exception {
        change("en_us", "{ \"button.approve\": \"Yes\" ");
        Messages.load(dir, "en_us");
        assertEquals("Approve", Messages.get("button.approve"));
        assertEquals(1, Messages.problems().size());
        assertTrue(Messages.problems().get(0).startsWith("lang/en_us.json has a mistake"));

        change("en_us", "{ \"button.aprove\": \"Yes\", \"button.deny\": {}, \"button.block\": \"Ban\" }");
        Messages.load(dir, "en_us");
        assertEquals("Ban", Messages.get("button.block"));
        assertEquals(2, Messages.problems().size());
    }

    @Test
    void anOwnLanguageWorksAndCannotLeaveTheFolder() throws Exception {
        change("pirate", "{ \"button.approve\": \"Aye\" }");
        Messages.load(dir, "pirate");
        assertEquals("Aye", Messages.get("button.approve"));
        assertEquals("Deny", Messages.get("button.deny"));

        Messages.load(dir, "../../evil");
        assertTrue(Files.isRegularFile(dir.resolve("lang/______evil.json")));
    }

    @Test
    void colorCodesWorkInTextsButNotInNames() throws Exception {
        change("en_us", "{ \"reject.unknown\": \"&c&lHi {0}! Q&A, R&b: https://a.b/?x=1&c=2&d=\" }");
        Messages.load(dir, "en_us");
        assertEquals("\u00a7c\u00a7lHi &4Bob! Q&A, R&b: https://a.b/?x=1&c=2&d=", Messages.colored("reject.unknown", "&4Bob"));
    }

    @Test
    void noOriginalTextContainsAColorCode() {
        for (String key : Messages.keys()) assertEquals(Messages.get(key), Messages.withColors(Messages.get(key)), key);
    }

    private void change(String language, String text) throws Exception {
        Files.createDirectories(dir.resolve("lang"));
        Files.writeString(dir.resolve("lang/" + language + ".json"), text);
    }
}
