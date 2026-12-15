package com.elite.power_snakes.service;

import com.elite.power_snakes.model.*;
import com.elite.power_snakes.repository.*;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PowerSnakeGameService {

    private final PlayerRepository playerRepository;
    private final GameRoomRepository roomRepository;
    private final RoomPlayerRepository roomPlayerRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final Random random = new Random();

    private final Map<Long, Integer> roomBestOf = new ConcurrentHashMap<>();
    private final Map<Long, Integer> roomHardLevel = new ConcurrentHashMap<>();
    private final Map<Long, Integer> roomRoundNumber = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> roomSuddenDeath = new ConcurrentHashMap<>();
    private final Map<Long, Map<Long, Integer>> roomSeriesWins = new ConcurrentHashMap<>();

    private static final Map<Integer, Integer> BASE_LADDERS = Map.of(
        4, 25,
        13, 46,
        33, 49,
        42, 63,
        50, 69,
        62, 81,
        74, 92
    );

    private static final Map<Integer, Integer> BASE_SNAKES = Map.of(
        27, 5,
        40, 3,
        43, 18,
        54, 31,
        66, 45,
        89, 53,
        99, 41
    );

    private static final int[][] EXTRA_HARD_SNAKES = {
        {64, 19},
        {79, 34},
        {93, 37},
        {97, 22}
    };

    private static final Set<Integer> POWER_TILES = Set.of(9, 21, 36, 57, 78, 86);
    private static final String[] COLORS = {"RED", "BLUE", "GREEN", "YELLOW"};

    public PowerSnakeGameService(PlayerRepository playerRepository,
                                 GameRoomRepository roomRepository,
                                 RoomPlayerRepository roomPlayerRepository,
                                 SimpMessagingTemplate messagingTemplate) {
        this.playerRepository = playerRepository;
        this.roomRepository = roomRepository;
        this.roomPlayerRepository = roomPlayerRepository;
        this.messagingTemplate = messagingTemplate;
    }

    public Player createPlayer(String name) {
        String clean = (name == null || name.isBlank()) ? "Player" : name.trim();
        Player p = new Player(clean);
        if (p.getUsername() == null || p.getUsername().isBlank()) {
            p.setUsername(clean + "_" + (random.nextInt(9000) + 1000));
        }
        return playerRepository.save(p);
    }

    public Player registerPlayer(String username, String password, String name) {
        String cleanUsername = (username != null && !username.isBlank()) ? username.trim() : name.trim();
        String displayName = (name != null && !name.isBlank()) ? name.trim() : cleanUsername;

        if (cleanUsername.isEmpty() || password == null || password.isBlank()) {
            throw new RuntimeException("Username and password are required");
        }

        if (playerRepository.findByUsername(cleanUsername).isPresent()) {
            throw new RuntimeException("Username already exists");
        }

        Player player = new Player(cleanUsername, password, displayName);
        return playerRepository.save(player);
    }

    public Player loginPlayer(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new RuntimeException("Please enter username and password");
        }

        Player player = playerRepository.findByUsername(username.trim())
                .orElseThrow(() -> new RuntimeException("Invalid username or password"));

        if (!password.equals(player.getPassword())) {
            throw new RuntimeException("Invalid username or password");
        }

        return player;
    }

    @Transactional
    public GameRoom createRoom(Long hostPlayerId) {
        return createRoom(hostPlayerId, 3, 1);
    }

    @Transactional
    public GameRoom createRoom(Long hostPlayerId, int bestOf, int hardLevel) {
        Player host = playerRepository.findById(hostPlayerId)
                .orElseThrow(() -> new RuntimeException("Player not found"));

        int normalizedBestOf = (bestOf == 5) ? 5 : 3;
        int normalizedHard = Math.max(1, Math.min(5, hardLevel));

        String code = generateRoomCode();
        GameRoom room = new GameRoom(code);
        room.setStatus("WAITING");
        room.setCurrentTurnPlayerId(host.getId());
        room = roomRepository.save(room);

        roomBestOf.put(room.getId(), normalizedBestOf);
        roomHardLevel.put(room.getId(), normalizedHard);
        roomRoundNumber.put(room.getId(), 1);
        roomSuddenDeath.put(room.getId(), false);
        Map<Long, Integer> winsMap = new ConcurrentHashMap<>();
        winsMap.put(host.getId(), 0);
        roomSeriesWins.put(room.getId(), winsMap);

        RoomPlayer rp = new RoomPlayer();
        rp.setRoomId(room.getId());
        rp.setPlayerId(host.getId());
        rp.setPlayerName(host.getName());
        rp.setTokenColor(COLORS[0]);
        rp.setPosition(1);
        roomPlayerRepository.save(rp);

        broadcastRoomState(room.getId(), null);
        return room;
    }

    @Transactional
    public Map<String, Object> joinRoom(String roomCode, Long playerId) {
        GameRoom room = roomRepository.findByRoomCode(roomCode)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        if (!"WAITING".equals(room.getStatus())) {
            throw new RuntimeException("Game already started or finished");
        }

        Player player = playerRepository.findById(playerId)
                .orElseThrow(() -> new RuntimeException("Player not found"));

        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(room.getId());
        if (players.size() >= 4) {
            throw new RuntimeException("Room is full (max 4 players)");
        }

        boolean alreadyJoined = players.stream().anyMatch(p -> p.getPlayerId().equals(playerId));
        if (!alreadyJoined) {
            RoomPlayer rp = new RoomPlayer();
            rp.setRoomId(room.getId());
            rp.setPlayerId(player.getId());
            rp.setPlayerName(player.getName());
            rp.setTokenColor(COLORS[players.size()]);
            rp.setPosition(1);
            roomPlayerRepository.save(rp);
        }

        roomSeriesWins.computeIfAbsent(room.getId(), k -> new ConcurrentHashMap<>())
                .putIfAbsent(playerId, 0);

        Map<String, Object> state = getRoomState(room.getId());
        broadcastRoomState(room.getId(), state);
        return state;
    }

    @Transactional
    public Map<String, Object> startGame(Long roomId) {
        GameRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(roomId);
        if (players.size() < 2) {
            throw new RuntimeException("At least 2 players required to start");
        }

        roomBestOf.putIfAbsent(roomId, 3);
        roomHardLevel.putIfAbsent(roomId, 1);
        roomRoundNumber.putIfAbsent(roomId, 1);
        roomSuddenDeath.putIfAbsent(roomId, false);
        Map<Long, Integer> winsMap = roomSeriesWins.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>());
        for (RoomPlayer p : players) {
            winsMap.putIfAbsent(p.getPlayerId(), 0);
        }

        room.setStatus("IN_PROGRESS");
        room.setCurrentTurnPlayerId(players.get(0).getPlayerId());
        roomRepository.save(room);

        Map<String, Object> state = getRoomState(roomId);
        state.put("event", "Match started! " + players.get(0).getPlayerName() + "'s turn.");
        broadcastRoomState(roomId, state);
        return state;
    }

    @Transactional
    public Map<String, Object> rollDice(Long roomId, Long playerId, boolean useBoost) {
        GameRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        if (!"IN_PROGRESS".equals(room.getStatus())) {
            throw new RuntimeException("Game is not in progress");
        }

        if (!playerId.equals(room.getCurrentTurnPlayerId())) {
            throw new RuntimeException("Not this player's turn");
        }

        int hardLevel = roomHardLevel.getOrDefault(roomId, 1);
        boolean suddenDeath = roomSuddenDeath.getOrDefault(roomId, false);
        Map<Integer, Integer> activeSnakes = getActiveSnakes(hardLevel);

        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(roomId);
        RoomPlayer currentRp = players.stream()
                .filter(p -> p.getPlayerId().equals(playerId))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Player not in room"));

        String eventLog;

        if (currentRp.getSkipNextTurns() > 0) {
            currentRp.setSkipNextTurns(currentRp.getSkipNextTurns() - 1);
            roomPlayerRepository.save(currentRp);
            eventLog = currentRp.getPlayerName() + " skipped turn (freeze effect).";
            advanceTurn(room, players, currentRp.getPlayerId());
            roomRepository.save(room);

            Map<String, Object> res = getRoomState(roomId);
            res.put("dice", 1);
            res.put("effectiveSteps", 0);
            res.put("event", eventLog);
            broadcastRoomState(roomId, res);
            return res;
        }

        int dice = random.nextInt(6) + 1;
        int steps = dice;

        if (useBoost && currentRp.getBoostCharges() > 0) {
            currentRp.setBoostCharges(currentRp.getBoostCharges() - 1);
            steps += 2;
        }

        int oldPos = currentRp.getPosition();
        int targetPos = oldPos + steps;

        if (suddenDeath && dice == 6) {
            targetPos = Math.max(1, oldPos - 2);
            eventLog = currentRp.getPlayerName() + " rolled a risky 6 in SUDDEN DEATH! Slid back to " + targetPos + "!";
            currentRp.setPosition(targetPos);
        } else if (targetPos > 100) {
            targetPos = oldPos;
            eventLog = currentRp.getPlayerName() + " rolled " + steps + " but needs exact roll to reach 100.";
        } else {
            eventLog = currentRp.getPlayerName() + " moved from " + oldPos + " to " + targetPos;

            if (BASE_LADDERS.containsKey(targetPos)) {
                int ladderTop = BASE_LADDERS.get(targetPos);
                eventLog += " -> Climbed Ladder to " + ladderTop + "!";
                targetPos = ladderTop;
            } else if (activeSnakes.containsKey(targetPos)) {
                int snakeTail = activeSnakes.get(targetPos);
                if (currentRp.getShieldCharges() > 0) {
                    currentRp.setShieldCharges(currentRp.getShieldCharges() - 1);
                    eventLog += " -> Shield blocked Snake bite at " + targetPos + "!";
                } else if (suddenDeath) {
                    targetPos = 1;
                    eventLog += " -> SUDDEN DEATH SNAKE BITE! Reset to 1!";
                } else {
                    eventLog += " -> Bitten by Snake! Slid down to " + snakeTail;
                    targetPos = snakeTail;
                }
            }

            currentRp.setPosition(targetPos);

            if (POWER_TILES.contains(targetPos)) {
                String granted = grantRandomPower(currentRp);
                eventLog += " -> Landed on Power Tile (" + targetPos + ") and got " + granted + "!";
            }
        }

        roomPlayerRepository.save(currentRp);

        if (currentRp.getPosition() == 100) {
            int bestOf = roomBestOf.getOrDefault(roomId, 3);
            int targetWins = (bestOf == 5) ? 3 : 2;
            int roundNum = roomRoundNumber.getOrDefault(roomId, 1);

            Map<Long, Integer> winsMap = roomSeriesWins.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>());
            int newWins = winsMap.getOrDefault(currentRp.getPlayerId(), 0) + 1;
            winsMap.put(currentRp.getPlayerId(), newWins);

            eventLog += " -> Round " + roundNum + " won by " + currentRp.getPlayerName()
                    + " (" + newWins + "/" + targetWins + " series wins)!";

            if (newWins >= targetWins || suddenDeath) {
                room.setStatus("FINISHED");
                room.setWinnerId(currentRp.getPlayerId());
                roomRepository.save(room);

                playerRepository.findById(currentRp.getPlayerId()).ifPresent(p -> {
                    p.setTotalWins(p.getTotalWins() + 1);
                    playerRepository.save(p);
                });
                eventLog += " -> SERIES CHAMPION: " + currentRp.getPlayerName() + "!";
            } else {
                boolean isTieScore = (bestOf == 3 && newWins == 1 && winsMap.values().stream().filter(w -> w == 1).count() >= 2)
                        || (bestOf == 5 && newWins == 2 && winsMap.values().stream().filter(w -> w == 2).count() >= 2);
                if (isTieScore) {
                    roomSuddenDeath.put(roomId, true);
                    eventLog += " -> SCORE TIED! SUDDEN DEATH ACTIVATED FOR NEXT ROUND!";
                }
                room.setStatus("ROUND_OVER");
                room.setWinnerId(currentRp.getPlayerId());
                roomRepository.save(room);
                eventLog += " -> Click Next Round to continue!";
            }
        } else {
            boolean bonusTurn = (dice == 6 && !suddenDeath);
            if (!bonusTurn) {
                advanceTurn(room, players, currentRp.getPlayerId());
            } else {
                eventLog += " -> Rolled 6! Bonus turn!";
            }
            roomRepository.save(room);
        }

        Map<String, Object> res = getRoomState(roomId);
        res.put("dice", dice);
        res.put("effectiveSteps", steps);
        res.put("event", eventLog);
        broadcastRoomState(roomId, res);
        return res;
    }

    @Transactional
    public Map<String, Object> useSwapPower(Long roomId, Long playerId, Long targetPlayerId) {
        GameRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        if (!"IN_PROGRESS".equals(room.getStatus())) {
            throw new RuntimeException("Game is not in progress");
        }

        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(roomId);
        RoomPlayer actor = players.stream()
                .filter(p -> p.getPlayerId().equals(playerId))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Actor not found"));

        RoomPlayer target = players.stream()
                .filter(p -> p.getPlayerId().equals(targetPlayerId))
                .findFirst()
                .orElseThrow(() -> new RuntimeException("Target not found"));

        if (actor.getSwapCharges() <= 0) {
            throw new RuntimeException("No Swap power charges available");
        }

        actor.setSwapCharges(actor.getSwapCharges() - 1);
        int tempPos = actor.getPosition();
        actor.setPosition(target.getPosition());
        target.setPosition(tempPos);

        roomPlayerRepository.save(actor);
        roomPlayerRepository.save(target);

        Map<String, Object> res = getRoomState(roomId);
        res.put("event", actor.getPlayerName() + " swapped positions with " + target.getPlayerName() + "!");
        broadcastRoomState(roomId, res);
        return res;
    }

    @Transactional
    public Map<String, Object> restartGame(Long roomId) {
        GameRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(roomId);
        if (players.isEmpty()) {
            return Map.of("error", "No players in room");
        }

        for (RoomPlayer rp : players) {
            rp.setPosition(1);
            rp.setShieldCharges(0);
            rp.setBoostCharges(0);
            rp.setSwapCharges(0);
            rp.setSkipNextTurns(0);
            roomPlayerRepository.save(rp);
        }

        boolean seriesWasFinished = "FINISHED".equals(room.getStatus());
        Map<Long, Integer> winsMap = roomSeriesWins.computeIfAbsent(roomId, k -> new ConcurrentHashMap<>());

        if (seriesWasFinished) {
            for (RoomPlayer rp : players) {
                winsMap.put(rp.getPlayerId(), 0);
            }
            roomRoundNumber.put(roomId, 1);
            roomSuddenDeath.put(roomId, false);
        } else {
            roomRoundNumber.put(roomId, roomRoundNumber.getOrDefault(roomId, 1) + 1);
        }

        boolean isSuddenDeath = roomSuddenDeath.getOrDefault(roomId, false);
        room.setStatus("IN_PROGRESS");
        room.setWinnerId(null);
        room.setCurrentTurnPlayerId(players.get(0).getPlayerId());
        roomRepository.save(room);

        int nextRound = roomRoundNumber.getOrDefault(roomId, 1);
        Map<String, Object> res = getRoomState(roomId);
        String prefix = seriesWasFinished
                ? "New tournament series started! "
                : (isSuddenDeath ? "🔥 SUDDEN DEATH ROUND " + nextRound + " STARTED! " : "Round " + nextRound + " started! ");
        res.put("event", prefix + players.get(0).getPlayerName() + "'s turn.");
        broadcastRoomState(roomId, res);
        return res;
    }

    public Map<String, Object> getRoomState(Long roomId) {
        GameRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("Room not found"));
        List<RoomPlayer> players = roomPlayerRepository.findByRoomIdOrderByIdAsc(roomId);

        int bestOf = roomBestOf.getOrDefault(roomId, 3);
        int hardLevel = roomHardLevel.getOrDefault(roomId, 1);
        int roundNumber = roomRoundNumber.getOrDefault(roomId, 1);
        boolean suddenDeath = roomSuddenDeath.getOrDefault(roomId, false);
        int targetWins = (bestOf == 5) ? 3 : 2;
        Map<Long, Integer> winsMap = roomSeriesWins.getOrDefault(roomId, Map.of());

        List leaderboardRows = new ArrayList();
        List allPlayers = new ArrayList(playerRepository.findAll());
        Collections.sort(allPlayers, (a, b) -> Integer.compare(((Player) b).getTotalWins(), ((Player) a).getTotalWins()));
        for (int i = 0; i < allPlayers.size() && i < 8; i++) {
            Player p = (Player) allPlayers.get(i);
            Map row = new LinkedHashMap();
            row.put("id", p.getId());
            row.put("name", p.getName());
            row.put("totalWins", p.getTotalWins());
            row.put("seriesWins", winsMap.getOrDefault(p.getId(), 0));
            leaderboardRows.add(row);
        }

        Map state = new LinkedHashMap();
        state.put("room", room);
        state.put("players", players);
        state.put("ladders", BASE_LADDERS);
        state.put("snakes", getActiveSnakes(hardLevel));
        state.put("powerTiles", POWER_TILES);
        state.put("bestOf", bestOf);
        state.put("targetWins", targetWins);
        state.put("hardLevel", hardLevel);
        state.put("roundNumber", roundNumber);
        state.put("suddenDeath", suddenDeath);
        state.put("seriesWins", winsMap);
        state.put("leaderboard", leaderboardRows);
        return state;
    }

    private void broadcastRoomState(Long roomId, Map<String, Object> payload) {
        try {
            Map<String, Object> body = (payload != null) ? payload : getRoomState(roomId);
            messagingTemplate.convertAndSend("/topic/rooms/" + roomId, (Object) body);
        } catch (Exception ignored) {
        }
    }

    private Map<Integer, Integer> getActiveSnakes(int hardLevel) {
        Map<Integer, Integer> snakes = new LinkedHashMap<>(BASE_SNAKES);
        int extraCount = Math.max(0, Math.min(EXTRA_HARD_SNAKES.length, hardLevel - 1));
        for (int i = 0; i < extraCount; i++) {
            snakes.put(EXTRA_HARD_SNAKES[i][0], EXTRA_HARD_SNAKES[i][1]);
        }
        return snakes;
    }

    private String grantRandomPower(RoomPlayer rp) {
        int pick = random.nextInt(3);
        if (pick == 0) {
            rp.setShieldCharges(rp.getShieldCharges() + 1);
            return "SHIELD";
        } else if (pick == 1) {
            rp.setBoostCharges(rp.getBoostCharges() + 1);
            return "BOOST (+2)";
        } else {
            rp.setSwapCharges(rp.getSwapCharges() + 1);
            return "SWAP";
        }
    }

    private void advanceTurn(GameRoom room, List<RoomPlayer> players, Long currentPlayerId) {
        int idx = 0;
        for (int i = 0; i < players.size(); i++) {
            if (players.get(i).getPlayerId().equals(currentPlayerId)) {
                idx = i;
                break;
            }
        }
        int nextIdx = (idx + 1) % players.size();
        room.setCurrentTurnPlayerId(players.get(nextIdx).getPlayerId());
    }

    private String generateRoomCode() {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            sb.append(chars.charAt(random.nextInt(chars.length())));
        }
        return sb.toString();
    }
}