package com.elite.power_snakes.repository;

import com.elite.power_snakes.model.RoomPlayer;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface RoomPlayerRepository extends JpaRepository<RoomPlayer, Long> {
    List<RoomPlayer> findByRoomIdOrderByIdAsc(Long roomId);
}