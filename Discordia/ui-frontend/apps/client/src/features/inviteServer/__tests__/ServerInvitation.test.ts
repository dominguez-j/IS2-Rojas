import {describeInvitationLimits} from '../model/ServerInvitation';

describe('describeInvitationLimits', () => {
  it('describe un enlace con vencimiento y usos limitados', () => {
    expect(describeInvitationLimits({maxAgeSeconds: 3600, maxUses: 5})).toBe(
      'El enlace vence en 1 hora y se puede usar 5 veces.',
    );
  });

  it('describe un enlace de un solo uso', () => {
    expect(
      describeInvitationLimits({maxAgeSeconds: 7 * 24 * 3600, maxUses: 1}),
    ).toBe('El enlace vence en 7 días y se puede usar 1 vez.');
  });

  it('describe un enlace sin límites', () => {
    expect(describeInvitationLimits({maxAgeSeconds: 0, maxUses: 0})).toBe(
      'El enlace no vence y no tiene límite de usos.',
    );
  });
});
