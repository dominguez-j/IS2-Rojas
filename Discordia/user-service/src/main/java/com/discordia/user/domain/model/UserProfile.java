package com.discordia.user.domain.model;

import com.discordia.user.domain.model.valueObject.Alias;
import com.discordia.user.domain.model.valueObject.CreationDate;
import com.discordia.user.domain.model.valueObject.Description;
import com.discordia.user.domain.model.valueObject.ProfileMetadata;
import com.discordia.user.domain.model.valueObject.ProfileStatusText;
import com.discordia.user.domain.model.valueObject.UserProfileChanges;
import com.discordia.user.domain.model.valueObject.UserProfileState;
import com.discordia.user.domain.model.valueObject.UserProfileStateSource;
import com.discordia.user.domain.model.valueObject.Username;
import com.discordia.user.domain.policy.profile.ProfileParametersPolicy;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class UserProfile {
  private final UUID profileId;
  private final Username username;
  private Alias alias;
  private Description description;
  private UserProfileState state;
  private UserProfileStateSource stateSource;
  private ProfileStatusText statusText;
  private ProfileMetadata metadata;

  public UserProfile(
      UUID profileId,
      Username username,
      Alias alias,
      Description description,
      UserProfileState state,
      String statusText,
      ProfileMetadata metadata) {
    this(
        profileId,
        username,
        alias,
        description,
        state,
        UserProfileStateSource.MANUAL,
        statusText,
        metadata);
  }

  public UserProfile(
      UUID profileId,
      Username username,
      Alias alias,
      Description description,
      UserProfileState state,
      UserProfileStateSource stateSource,
      String statusText,
      ProfileMetadata metadata) {
    ProfileParametersPolicy.validateRequiredProfileFields(
        profileId, username, alias, description, state, metadata);
    this.profileId = profileId;
    this.username = username;
    this.alias = alias;
    this.description = description;
    this.state = state;
    this.stateSource = normalizedSource(state, stateSource);
    this.statusText = new ProfileStatusText(statusText == null ? "" : statusText);
    this.metadata = metadata;
  }

  /**
   * Construye el perfil inicial durante el alta de cuenta. Usa el username como alias, estado
   * ONLINE, descripción y texto de estado vacíos, sin fechas de edición ni baja lógica.
   *
   * @param newProfileId identificador asignado por el handler de creación de perfil
   * @param accountOwnerUsername identidad de la cuenta a la que pertenecerá el perfil
   * @param accountCreationTime fecha de creación de esa cuenta, usada como fecha inicial del perfil
   * @return perfil inicial validado, todavía sin guardar en persistencia
   */
  public static UserProfile createInitialProfileForAccount(
      UUID newProfileId, Username accountOwnerUsername, Instant accountCreationTime) {
    return new UserProfile(
        newProfileId,
        accountOwnerUsername,
        new Alias(accountOwnerUsername.value()),
        new Description(""),
        UserProfileState.ONLINE,
        "",
        new ProfileMetadata(new CreationDate(accountCreationTime), null, null));
  }

  public UUID profileId() {
    return profileId;
  }

  public Username username() {
    return username;
  }

  public Alias alias() {
    return alias;
  }

  public Description description() {
    return description;
  }

  public UserProfileState state() {
    return state;
  }

  public UserProfileStateSource stateSource() {
    return stateSource;
  }

  public String statusText() {
    return statusText.value();
  }

  public ProfileMetadata metadata() {
    return metadata;
  }

  public void changeAlias(Alias newAlias, Instant changedAt) {
    Objects.requireNonNull(changedAt, "Update date cannot be empty");
    alias = Objects.requireNonNull(newAlias, "Alias cannot be empty");
    touch(changedAt);
  }

  public void changeDescription(Description newDescription, Instant changedAt) {
    Objects.requireNonNull(changedAt, "Update date cannot be empty");
    description = Objects.requireNonNull(newDescription, "Description cannot be empty");
    touch(changedAt);
  }

  public void changeState(UserProfileState newState, Instant changedAt) {
    Objects.requireNonNull(changedAt, "Update date cannot be empty");
    state = Objects.requireNonNull(newState, "Profile state cannot be empty");
    stateSource = UserProfileStateSource.MANUAL;
    touch(changedAt);
  }

  public void update(UserProfileChanges changes, Instant changedAt) {
    Objects.requireNonNull(changes, "Profile changes cannot be empty");
    Objects.requireNonNull(changedAt, "Update date cannot be empty");
    ProfileStatusText nextStatus =
        changes.statusText() == null ? statusText : new ProfileStatusText(changes.statusText());
    if (changes.alias() != null) {
      alias = changes.alias();
    }
    if (changes.description() != null) {
      description = changes.description();
    }
    if (changes.state() != null) {
      applyState(changes.state(), changes.stateSource());
    }
    if (changes.statusText() != null) {
      statusText = nextStatus;
    }
    touch(changedAt);
  }

  /** Registra una edición de presentación asociada al avatar sin alterar los datos del perfil. */
  public void recordAvatarCropChange(Instant changedAt) {
    touch(changedAt);
  }

  public void disable(Instant deletedAt) {
    metadata =
        metadata.deletedAt(Objects.requireNonNull(deletedAt, "Deletion date cannot be empty"));
  }

  public boolean isEnabled() {
    return metadata.deletedAt() == null;
  }

  /**
   * Un cambio por inactividad nunca pisa una elección del usuario, aunque la haya hecho desde otro
   * dispositivo: el ausente automático solo parte de {@code ONLINE}, y la vuelta a {@code ONLINE}
   * solo deshace un ausente automático. En cualquier otro caso se conserva el estado actual.
   */
  private void applyState(UserProfileState requested, UserProfileStateSource source) {
    if (source != UserProfileStateSource.INACTIVITY) {
      state = requested;
      stateSource = UserProfileStateSource.MANUAL;
      return;
    }
    boolean automaticallyIdle =
        state == UserProfileState.IDLE && stateSource == UserProfileStateSource.INACTIVITY;
    if (requested == UserProfileState.IDLE
        && (state == UserProfileState.ONLINE || automaticallyIdle)) {
      state = UserProfileState.IDLE;
      stateSource = UserProfileStateSource.INACTIVITY;
    } else if (requested == UserProfileState.ONLINE && automaticallyIdle) {
      state = UserProfileState.ONLINE;
      stateSource = UserProfileStateSource.MANUAL;
    }
  }

  private static UserProfileStateSource normalizedSource(
      UserProfileState state, UserProfileStateSource source) {
    return state == UserProfileState.IDLE && source == UserProfileStateSource.INACTIVITY
        ? UserProfileStateSource.INACTIVITY
        : UserProfileStateSource.MANUAL;
  }

  private void touch(Instant changedAt) {
    metadata = metadata.updatedAt(Objects.requireNonNull(changedAt, "Update date cannot be empty"));
  }
}
