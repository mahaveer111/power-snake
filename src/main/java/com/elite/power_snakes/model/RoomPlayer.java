package com.elite.power_snakes.model;

import jakarta.persistence.*;

@Entity
@Table(name = "room_players")
public class RoomPlayer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long roomId;
    private Long playerId;
    private String playerName;
    private String tokenColor;

    private int position = 0;
    private int shieldCharges = 0;
    private int boostCharges = 0;
    private int swapCharges = 0;
    private int skipNextTurns = 0;

    public Long getId() { return id; }
    public Long getRoomId() { return roomId; }
    public void setRoomId(Long roomId) { this.roomId = roomId; }
    public Long getPlayerId() { return playerId; }
    public void setPlayerId(Long playerId) { this.playerId = playerId; }
    public String getPlayerName() { return playerName; }
    public void setPlayerName(String playerName) { this.playerName = playerName; }
    public String getTokenColor() { return tokenColor; }
    public void setTokenColor(String tokenColor) { this.tokenColor = tokenColor; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
    public int getShieldCharges() { return shieldCharges; }
    public void setShieldCharges(int shieldCharges) { this.shieldCharges = shieldCharges; }
    public int getBoostCharges() { return boostCharges; }
    public void setBoostCharges(int boostCharges) { this.boostCharges = boostCharges; }
    public int getSwapCharges() { return swapCharges; }
    public void setSwapCharges(int swapCharges) { this.swapCharges = swapCharges; }
    public int getSkipNextTurns() { return skipNextTurns; }
    public void setSkipNextTurns(int skipNextTurns) { this.skipNextTurns = skipNextTurns; }
}