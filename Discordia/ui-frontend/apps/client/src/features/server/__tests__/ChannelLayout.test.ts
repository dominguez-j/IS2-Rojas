import {
  applyChannelLayoutPreferences,
  moveCategory,
  moveChannelToCategory,
  preferencesForCategories,
} from '../model/ChannelLayout';
import type {ChannelCategory} from '../model/ServerModel';

const categories: ChannelCategory[] = [
  {
    id: 'default',
    title: 'Sin categoría',
    index: 0,
    channels: [],
  },
  {
    id: 'text',
    title: 'Canales de texto',
    index: 1,
    channels: [
      {id: 'general', name: 'general', kind: 'text', index: 0},
      {
        id: 'announcements',
        name: 'announcements',
        kind: 'announcement',
        index: 1,
      },
    ],
  },
  {
    id: 'voice',
    title: 'Canales de voz',
    index: 2,
    channels: [{id: 'lounge', name: 'lounge', kind: 'voice', index: 0}],
  },
  {id: 'events', title: 'Eventos', index: 3, channels: []},
];

describe('channel layout operations', () => {
  it('moves a channel between categories without changing its data', () => {
    const moved = moveChannelToCategory(categories, 'general', 'events');

    expect(moved[1]?.channels.map(channel => channel.id)).toEqual([
      'announcements',
    ]);
    expect(moved[3]?.channels).toEqual([categories[1]?.channels[0]]);
    expect(moved[3]?.channels[0]?.index).toBe(0);
    expect(moved[2]).toEqual(categories[2]);
    expect(
      moveChannelToCategory(categories, 'general', 'text').map(category =>
        category.channels.map(channel => channel.id),
      )[1],
    ).toEqual(['announcements', 'general']);
    expect(moveChannelToCategory(categories, 'announcements', 'text')).toBe(
      categories,
    );
  });

  it('inserts unassigned channels at the beginning of the default area', () => {
    const moved = moveChannelToCategory(categories, 'lounge', 'default', 0);

    expect(
      moved[0]?.channels.map(channel => [channel.id, channel.index]),
    ).toEqual([['lounge', 0]]);
    expect(moved[2]?.channels.map(channel => channel.id)).toEqual([]);
  });

  it('reorders channels within their category and keeps contiguous indexes', () => {
    const moved = moveChannelToCategory(categories, 'general', 'text', 2);

    expect(
      moved[1]?.channels.map(channel => [channel.id, channel.index]),
    ).toEqual([
      ['announcements', 0],
      ['general', 1],
    ]);
  });

  it('persists and restores each channel index within its category', () => {
    const moved = moveChannelToCategory(categories, 'general', 'text', 2);
    const restored = applyChannelLayoutPreferences(
      {
        id: 'server',
        name: 'Server',
        label: 'S',
        color: '#000000',
        ownerUsername: 'mateo',
        myPermissions: [],
        categories,
      },
      preferencesForCategories(moved),
    );

    expect(
      restored.categories
        .find(category => category.id === 'text')
        ?.channels.map(channel => [channel.id, channel.index]),
    ).toEqual([
      ['announcements', 0],
      ['general', 1],
    ]);
  });

  it('moves categories before or after the drop target', () => {
    expect(
      moveCategory(categories, 'events', 'text', 'before').map(item => item.id),
    ).toEqual(['default', 'events', 'text', 'voice']);
    expect(
      moveCategory(categories, 'text', 'voice', 'after').map(item => item.id),
    ).toEqual(['default', 'voice', 'text', 'events']);
    expect(moveCategory(categories, 'text', 'text', 'after')).toBe(categories);
  });

  it('restores saved category order and channel assignments', () => {
    const moved = moveChannelToCategory(categories, 'general', 'events');
    const reordered = moveCategory(moved, 'events', 'text', 'before');
    const restored = applyChannelLayoutPreferences(
      {
        id: 'server',
        name: 'Server',
        label: 'S',
        color: '#000000',
        ownerUsername: 'mateo',
        myPermissions: [],
        categories,
      },
      preferencesForCategories(reordered),
    );

    expect(restored.categories.map(category => category.id)).toEqual([
      'default',
      'events',
      'text',
      'voice',
    ]);
    expect(restored.categories[1]?.channels.map(channel => channel.id)).toEqual(
      ['general'],
    );
  });

  it('keeps the default category at index zero and newly created categories after it', () => {
    const withDefault: ChannelCategory[] = [
      ...categories.map((category, index) => ({...category, index})),
    ];

    const moved = moveCategory(withDefault, 'events', 'text', 'before');

    expect(moved.map(({id, index}) => [id, index])).toEqual([
      ['default', 0],
      ['events', 1],
      ['text', 2],
      ['voice', 3],
    ]);
    expect(moveCategory(moved, 'default', 'voice', 'after')).toBe(moved);
  });

  it('keeps a channel in its server category if a saved destination no longer exists', () => {
    const restored = applyChannelLayoutPreferences(
      {
        id: 'server',
        name: 'Server',
        label: 'S',
        color: '#000000',
        ownerUsername: 'mateo',
        myPermissions: [],
        categories,
      },
      {
        categoryOrder: ['unknown', 'voice'],
        channelCategoryById: {general: 'deleted-local-category'},
      },
    );

    expect(
      restored.categories
        .find(category => category.id === 'text')
        ?.channels.map(channel => channel.id),
    ).toEqual(['general', 'announcements']);
  });
});
