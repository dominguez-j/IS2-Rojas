package com.fiuba.chat.channel;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChannelRepository extends JpaRepository<Channel, Long> {
    boolean existsByNameIgnoreCase(String name);

    List<Channel> findAllByOrderByCreatedAtAsc();
}
