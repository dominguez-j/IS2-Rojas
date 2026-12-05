package com.discordia.user.adapter.out.persistence.block;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserBlockRepository extends JpaRepository<UserBlockEntity, UserBlockId> {
  @Query(
      """
      select case when count(block) > 0 then true else false end
      from UserBlockEntity block
      where (block.id.blockerUsername = :first and block.id.blockedUsername = :second)
         or (block.id.blockerUsername = :second and block.id.blockedUsername = :first)
      """)
  boolean existsEitherDirection(@Param("first") String first, @Param("second") String second);

  List<UserBlockEntity> findByIdBlockerUsernameOrderByCreatedAtAsc(String blockerUsername);

  @Modifying
  @Query(
      """
      delete from UserBlockEntity block
      where block.id.blockerUsername = :blocker
        and block.id.blockedUsername = :blocked
      """)
  int deletePair(@Param("blocker") String blocker, @Param("blocked") String blocked);
}
