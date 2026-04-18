package com.flutemc.link.queue;

import com.flutemc.link.api.dto.CommandDto;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PendingCommandTest {

    @Test
    void fromDtoCopiesAllFields() {
        // CommandDto does not expose setters, so construct via Gson to mimic
        // the real deserialisation path.
        String json = """
                {
                  "id": 42,
                  "player_uuid": "11111111-1111-1111-1111-111111111111",
                  "player_name": "Steve",
                  "command": "give {player} diamond 64",
                  "require_online": true
                }
                """;
        CommandDto dto = new Gson().fromJson(json, CommandDto.class);
        PendingCommand pc = PendingCommand.from(dto);

        assertEquals(42, pc.id());
        assertEquals("Steve", pc.playerName());
        assertEquals("11111111-1111-1111-1111-111111111111", pc.playerUuid());
        assertEquals("give {player} diamond 64", pc.command());
        assertTrue(pc.requireOnline());
        assertEquals(0, pc.attempts());
    }

    @Test
    void incrementAttemptsIsMonotonic() {
        PendingCommand pc = new PendingCommand(1, null, null, "x", false);
        pc.incrementAttempts();
        pc.incrementAttempts();
        pc.incrementAttempts();
        assertEquals(3, pc.attempts());
    }
}
