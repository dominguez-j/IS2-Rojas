import {signal} from '@preact/signals-react';
import {
  OrderedListResource,
  type OrderedListSource,
} from './OrderedListResource';
import type {CachedServerMember} from './ServerMembersCache';
import {MEMBER_CACHE_LIMITS} from './memberCacheLimits';

/** Conserva solo la pertenencia propia fuera de ventana para la jerarquía de moderación. */
export class ServerMemberDirectory extends OrderedListResource<CachedServerMember> {
  readonly ownMember = signal<CachedServerMember | null>(null);

  constructor(
    private readonly account: string,
    source: OrderedListSource<CachedServerMember>,
  ) {
    super(
      MEMBER_CACHE_LIMITS,
      source,
      member => member.username.toLowerCase(),
      (a, b) => JSON.stringify(a) === JSON.stringify(b),
    );
    this.configure(source);
  }

  override configure(source: OrderedListSource<CachedServerMember>): void {
    const rememberOwn = (items: CachedServerMember[]) => {
      this.ownMember.value =
        items.find(item => item.username.toLowerCase() === this.account) ??
        null;
    };
    super.configure({
      ...source,
      confirmed: items => {
        rememberOwn(items);
        source.confirmed?.(items);
      },
    });
  }

  override async invalidate(): Promise<void> {
    this.ownMember.value = null;
    await super.invalidate();
  }
}
