package com.flutemc.link.mod;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;

/** Core logs through java.util.logging; on a modded server that goes nowhere near logs/latest.log without this. */
final class Slf4jHandler extends Handler {

    private final Logger out = LoggerFactory.getLogger("FluteMCLink");

    static java.util.logging.Logger install(java.util.logging.Logger log) {
        log.setUseParentHandlers(false);
        log.addHandler(new Slf4jHandler());
        return log;
    }

    @Override
    public void publish(LogRecord r) {
        String msg = r.getMessage();
        Throwable t = r.getThrown();
        int level = r.getLevel().intValue();
        if (level >= Level.SEVERE.intValue()) out.error(msg, t);
        else if (level >= Level.WARNING.intValue()) out.warn(msg, t);
        else if (level >= Level.INFO.intValue()) out.info(msg, t);
        else out.debug(msg, t);
    }

    @Override public void flush() { }

    @Override public void close() { }
}
