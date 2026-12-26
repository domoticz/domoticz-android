package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.LogRedactor;

public class LogRedactorTest {
    @Test
    public void passcodeIsRedacted() {
        assertEquals("http://h/json.htm?idx=1&passcode=***&x=2",
                LogRedactor.redactUrl("http://h/json.htm?idx=1&passcode=s3cret%26&x=2"));
        assertEquals("http://h/json.htm?idx=1&passcode=***",
                LogRedactor.redactUrl("http://h/json.htm?idx=1&passcode=abc"));
    }

    @Test
    public void emptyPasscodeAndOtherParamsUntouched() {
        assertEquals("http://h/j?a=1&passcode=", LogRedactor.redactUrl("http://h/j?a=1&passcode="));
        assertEquals("http://h/j?a=1&b=2", LogRedactor.redactUrl("http://h/j?a=1&b=2"));
    }

    @Test
    public void seccodeAndBasicAuthAreRedacted() {
        assertEquals("https://***@h:8080/j?secstatus=1&seccode=***",
                LogRedactor.redactUrl("https://user:p%40ss@h:8080/j?secstatus=1&seccode=1234"));
    }

    @Test
    public void uppercaseParameterNameIsRedacted() {
        assertEquals("http://h/j?a=1&PASSCODE=***&b=2", LogRedactor.redactUrl("http://h/j?a=1&PASSCODE=abc&b=2"));
    }

    @Test
    public void passcodeAsFirstParameterIsRedacted() {
        assertEquals("http://h/j?passcode=***&a=1", LogRedactor.redactUrl("http://h/j?passcode=abc&a=1"));
    }

    @Test
    public void onlyTheCommandIsLoggedForOthers() {
        assertEquals("https://***@h:8080/json.htm?type=command&param=updateuservariable&idx=3&***",
                LogRedactor.forLog("https://u:p@h:8080/json.htm?type=command&param=updateuservariable&idx=3&vname=a&vvalue=s3cret#x"));
        assertEquals("http://h/json.htm?type=command&***",
                LogRedactor.forLog("http://h/json.htm?type=command&senderid=token&passcode=1"));
        assertEquals("http://h/json.htm?type=devices", LogRedactor.forLog("http://h/json.htm?type=devices"));
        assertEquals("http://h/json.htm", LogRedactor.forLog("http://h/json.htm"));
        assertNull(LogRedactor.forLog(null));
    }

    @Test
    public void tokenAndVariableValueAreRedacted() {
        assertEquals("http://h/j?senderid=***&vvalue=***", LogRedactor.redactUrl("http://h/j?senderid=abc&vvalue=s3cret"));
    }

    @Test
    public void pwdUserAndTokenAreRedacted() {
        assertEquals("http://h/j?user=***&PWD=***&token=***",
                LogRedactor.redactUrl("http://h/j?user=me&PWD=s3cret&token=abc"));
        String harmless = "http://h/j?userid=1&username2=a&mytoken=b&tokens=c&oldpwd=d&type=user&pwdx=e";
        assertEquals(harmless, LogRedactor.redactUrl(harmless));
    }

    @Test
    public void nullIsKept() {
        assertNull(LogRedactor.redactUrl(null));
    }
}
