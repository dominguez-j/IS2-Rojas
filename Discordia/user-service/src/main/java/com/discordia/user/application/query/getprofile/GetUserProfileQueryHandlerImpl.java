package com.discordia.user.application.query.getprofile;

import com.discordia.user.application.port.out.UserRepositoryPort;
import com.discordia.user.application.result.UserProfileDetails;
import com.discordia.user.domain.exception.ProfileNotFoundException;
import com.discordia.user.domain.model.AccountStatus;
import com.discordia.user.domain.model.User;
import com.discordia.user.domain.model.UserProfile;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.modelService.profile.ProfileVisibilityService;
import com.discordia.user.domain.port.out.UserProfileRepositoryPort;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Consulta el perfil y construye una respuesta con email privado sólo para su propietario. */
@Component
@RequiredArgsConstructor
public final class GetUserProfileQueryHandlerImpl implements GetUserProfileQueryHandler {
  private final UserProfileRepositoryPort userProfileRepository;
  private final UserRepositoryPort userAccountRepository;
  private final GetUserProfileMapper profileDetailsMapper;
  private final ProfileVisibilityService profileVisibilityService;

  @Override
  public UserProfileDetails handle(GetUserProfileQuery getProfileQuery) {
    Objects.requireNonNull(getProfileQuery, "Query cannot be empty");
    Username profileOwnerUsername = new Username(getProfileQuery.username());
    User profileOwnerAccount =
        userAccountRepository
            .findByUsername(profileOwnerUsername)
            .filter(ownerAccount -> ownerAccount.deletedAt() == null)
            .filter(ownerAccount -> ownerAccount.accountStatus() == AccountStatus.ACTIVE)
            .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
    UserProfile profileBeingRequested =
        userProfileRepository
            .findProfileWithoutLogicalDeletionByOwnerUsername(profileOwnerUsername)
            .orElseThrow(() -> new ProfileNotFoundException("Profile not found"));
    String ownerEmailVisibleToRequester =
        profileVisibilityService
            .findOwnerEmailVisibleToProfileRequester(
                profileBeingRequested,
                getProfileQuery.requesterUsername(),
                profileOwnerAccount.email())
            .orElse(null);
    return profileDetailsMapper.toDetails(profileBeingRequested, ownerEmailVisibleToRequester);
  }
}
