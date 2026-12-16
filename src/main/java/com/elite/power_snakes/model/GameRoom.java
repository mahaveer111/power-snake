package com.elite.power_snakes.model;

public class GameRoom {

    private Long id;

    private String roomCode;

    private String status = "WAITING"; // WAITING, IN_PROGRESS, FINISHED

    private Long currentTurnPlayerId;

    private Long winnerId;

    public GameRoom() {}

    public GameRoom(String roomCode) {
        this.roomCode = roomCode;
        this.status = "WAITING";
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRoomCode() { return roomCode; }
    public void setRoomCode(String roomCode) { this.roomCode = roomCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getCurrentTurnPlayerId() { return currentTurnPlayerId; }
    public void setCurrentTurnPlayerId(Long currentTurnPlayerId) { this.currentTurnPlayerId = currentTurnPlayerId; }
    public Long getWinnerId() { return winnerId; }
    public void setWinnerId(Long winnerId) { this.winnerId = winnerId; }
}
