package com.discordia.user.adapter.out.persistence.repository.avatar;

import com.discordia.user.adapter.out.persistence.entity.avatar.AvatarSettingsEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AvatarSettingsRepository extends JpaRepository<AvatarSettingsEntity, String> {}
