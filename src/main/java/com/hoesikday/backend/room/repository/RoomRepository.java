package com.hoesikday.backend.room.repository;

import com.hoesikday.backend.room.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoomRepository extends JpaRepository<Room, Long> {
}
