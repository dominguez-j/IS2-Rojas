import {isRefundable, type PointsMovement} from '../model/PointsModel';

const CREDIT: PointsMovement = {
  id: 'm-1',
  points: 550,
  reason: 'purchase',
  createdAt: '2026-11-20T12:00:00Z',
  purchaseId: 'purchase-1',
  refundableUntil: '2026-11-27T12:00:00Z',
};

describe('isRefundable', () => {
  it('se puede reembolsar hasta que vence el plazo', () => {
    expect(isRefundable(CREDIT, new Date('2026-11-27T11:59:00Z'))).toBe(true);
    expect(isRefundable(CREDIT, new Date('2026-11-27T12:01:00Z'))).toBe(false);
  });

  it('los movimientos sin plazo no se reembolsan', () => {
    const now = new Date('2026-11-21T12:00:00Z');

    expect(isRefundable({...CREDIT, refundableUntil: null}, now)).toBe(false);
    expect(isRefundable({...CREDIT, purchaseId: null}, now)).toBe(false);
  });
});
