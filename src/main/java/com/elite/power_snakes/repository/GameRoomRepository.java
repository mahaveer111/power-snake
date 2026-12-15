package com.elite.power_snakes.repository;

import com.elite.power_snakes.model.GameRoom;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface GameRoomRepository extends JpaRepository<GameRoom, Long> {
    Optional<GameRoom> findByRoomCode(String roomCode);
}