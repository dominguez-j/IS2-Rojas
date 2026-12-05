package com.discordia.server.adapter.out.persistence.blockedword;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface BlockedWordSeedRepository extends JpaRepository<BlockedWordSeedEntity, UUID> {}
