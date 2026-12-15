package com.elite.power_snakes.controller;

import com.elite.power_snakes.model.GameRoom;
import com.elite.power_snakes.model.Player;
import com.elite.power_snakes.service.PowerSnakeGameService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class RoomController {

    private final PowerSnakeGameService gameService;

    public RoomController(PowerSnakeGameService gameService) {
        this.gameService = gameService;
    }

    @PostMapping("/auth/register")
    public Map<String, Object> register(@RequestBody Map<String, String> body) {
        try {
            Player p = gameService.registerPlayer(
                    body.get("username"),
                    body.get("password"),
                    body.get("name")
            );
            return Map.of(
                    "id", p.getId(),
                    "username", p.getUsername(),
                    "name", p.getName(),
                    "totalWins", p.getTotalWins()
            );
        } catch (RuntimeException ex) {
            return Map.of("error", ex.getMessage());
        }
    }

    @PostMapping("/auth/login")
    public Map<String, Object> login(@RequestBody Map<String, String> body) {
        try {
            Player p = gameService.loginPlayer(
                    body.get("username"),
                    body.get("password")
            );
            return Map.of(
                    "id", p.getId(),
                    "username", p.getUsername(),
                    "name", p.getName(),
                    "totalWins", p.getTotalWins()
            );
        } catch (RuntimeException ex) {
            return Map.of("error", ex.getMessage());
        }
    }

    @PostMapping("/players")
    public Player createPlayer(@RequestBody Map<String, String> body) {
        return gameService.createPlayer(body.get("name"));
    }

    @PostMapping("/rooms")
    public GameRoom createRoom(@RequestBody Map<String, Object> body) {
        Long hostId = Long.valueOf(body.get("hostPlayerId").toString());
        int bestOf = body.get("bestOf") != null ? Integer.parseInt(body.get("bestOf").toString()) : 3;
        int hardLevel = body.get("hardLevel") != null ? Integer.parseInt(body.get("hardLevel").toString()) : 1;
        return gameService.createRoom(hostId, bestOf, hardLevel);
    }

    @PostMapping("/rooms/{roomCode}/join")
    public Map<String, Object> joinRoom(@PathVariable String roomCode,
                                        @RequestBody Map<String, Object> body) {
        Long playerId = Long.valueOf(body.get("playerId").toString());
        return gameService.joinRoom(roomCode, playerId);
    }

    @PostMapping("/rooms/{roomId}/start")
    public Map<String, Object> startGame(@PathVariable Long roomId) {
        return gameService.startGame(roomId);
    }

    @PostMapping("/rooms/{roomId}/roll")
    public Map<String, Object> rollDice(@PathVariable Long roomId,
                                        @RequestBody Map<String, Object> body) {
        Long playerId = Long.valueOf(body.get("playerId").toString());
        boolean useBoost = body.get("useBoost") != null && Boolean.parseBoolean(body.get("useBoost").toString());
        return gameService.rollDice(roomId, playerId, useBoost);
    }

    @PostMapping("/rooms/{roomId}/swap")
    public Map<String, Object> swapPosition(@PathVariable Long roomId,
                                            @RequestBody Map<String, Object> body) {
        Long playerId = Long.valueOf(body.get("playerId").toString());
        Long targetPlayerId = Long.valueOf(body.get("targetPlayerId").toString());
        return gameService.useSwapPower(roomId, playerId, targetPlayerId);
    }

    @PostMapping("/rooms/{roomId}/restart")
    public Map<String, Object> restartGame(@PathVariable Long roomId) {
        return gameService.restartGame(roomId);
    }

    @GetMapping("/rooms/{roomId}")
    public Map<String, Object> getRoom(@PathVariable Long roomId) {
        return gameService.getRoomState(roomId);
    }
}