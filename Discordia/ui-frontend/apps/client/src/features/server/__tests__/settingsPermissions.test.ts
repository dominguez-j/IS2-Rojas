import {
  allowedChannelSettingsTabs,
  allowedServerSettingsTabs,
  grantsInChannel,
  grantsPermission,
} from '../model/ServerModel';

describe('grantsPermission', () => {
  it('concede el permiso pedido cuando esta en la lista', () => {
    expect(
      grantsPermission(['manage_roles', 'view_channels'], 'manage_roles'),
    ).toBe(true);
  });

  it('niega el permiso pedido cuando no esta en la lista', () => {
    expect(grantsPermission(['view_channels'], 'manage_roles')).toBe(false);
  });

  it('administrator concede cualquier permiso, como en el backend', () => {
    expect(grantsPermission(['administrator'], 'ban_members')).toBe(true);
  });

  it('sin permisos (no miembro) no concede nada', () => {
    expect(grantsPermission([], 'view_channels')).toBe(false);
    expect(grantsPermission(undefined, 'view_channels')).toBe(false);
  });
});

describe('grantsInChannel', () => {
  it('concede cuando el servidor y el canal activo tienen el permiso', () => {
    expect(
      grantsInChannel(
        ['add_reactions'],
        {myPermissions: ['add_reactions']},
        'add_reactions',
      ),
    ).toBe(true);
  });

  it('niega cuando un override del canal saca el permiso aunque el servidor lo tenga', () => {
    expect(
      grantsInChannel(
        ['add_reactions'],
        {myPermissions: ['view_channels']},
        'add_reactions',
      ),
    ).toBe(false);
  });

  it('niega cuando el servidor no lo tiene (por ejemplo, por un silencio)', () => {
    expect(
      grantsInChannel(
        ['view_channels'],
        {myPermissions: ['add_reactions']},
        'add_reactions',
      ),
    ).toBe(false);
  });

  it('sin canal activo alcanza con el permiso del servidor', () => {
    expect(grantsInChannel(['add_reactions'], null, 'add_reactions')).toBe(
      true,
    );
  });
});

describe('allowedServerSettingsTabs', () => {
  it('el propietario ve editar y eliminar ademas de las secciones de miembro', () => {
    // El backend al propietario le devuelve solo `administrator`; el owner no depende de permisos.
    expect(allowedServerSettingsTabs(['administrator'], true)).toEqual([
      'edit',
      'roles',
      'members',
      'invites',
      'bans',
      'blocked-words',
      'audit-log',
      'reports',
      'emojis',
      'delete',
    ]);
  });

  it('un miembro sin permisos ve miembros, invitaciones y emojis (sin gestionarlos)', () => {
    expect(allowedServerSettingsTabs([], false)).toEqual([
      'members',
      'invites',
      'emojis',
    ]);
  });

  it('manage_roles habilita la pestaña de roles y ban_members la de baneos', () => {
    expect(
      allowedServerSettingsTabs(['ban_members', 'manage_roles'], false),
    ).toEqual(['roles', 'members', 'invites', 'bans', 'emojis']);
  });

  it('manage_messages habilita la pestaña de palabras prohibidas', () => {
    expect(allowedServerSettingsTabs(['manage_messages'], false)).toEqual([
      'members',
      'invites',
      'blocked-words',
      'emojis',
    ]);
  });

  it('view_audit_log habilita la pestaña del registro de auditoría', () => {
    expect(allowedServerSettingsTabs(['view_audit_log'], false)).toEqual([
      'members',
      'invites',
      'audit-log',
      'emojis',
    ]);
  });

  it('un administrador por rol ve todo menos editar y eliminar, que son del duenio', () => {
    expect(allowedServerSettingsTabs(['administrator'], false)).toEqual([
      'roles',
      'members',
      'invites',
      'bans',
      'blocked-words',
      'audit-log',
      'reports',
      'emojis',
    ]);
  });
});

describe('allowedChannelSettingsTabs', () => {
  it('manage_channels habilita editar y eliminar', () => {
    expect(allowedChannelSettingsTabs(['manage_channels'])).toEqual([
      'edit',
      'delete',
    ]);
  });

  it('manage_roles habilita solo la pestaña de permisos', () => {
    expect(allowedChannelSettingsTabs(['manage_roles'])).toEqual([
      'permissions',
    ]);
  });

  it('un administrador ve las tres pestañas', () => {
    expect(allowedChannelSettingsTabs(['administrator'])).toEqual([
      'edit',
      'permissions',
      'delete',
    ]);
  });

  it('sin ningun permiso la pantalla no tiene nada que mostrar', () => {
    expect(allowedChannelSettingsTabs(['view_channels'])).toEqual([]);
  });
});
