package com.ldtteam.blockui.mod;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Logging utility (library-only vendored copy; no Forge @Mod entry). */
public final class Log
{
    private static Logger logger = null;

    private Log() {}

    public static Logger getLogger()
    {
        if (logger == null)
        {
            logger = LogManager.getLogger("blockui");
        }
        return logger;
    }
}