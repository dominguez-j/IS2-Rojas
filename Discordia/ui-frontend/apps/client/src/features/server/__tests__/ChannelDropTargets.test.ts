import type {ChannelDropTargetRect} from '../model/ChannelDropTargets';
import {
  acceptsChannelDragItem,
  channelDragItemKey,
  isSameChannelDragItem,
  resolveChannelDropTarget,
} from '../model/ChannelDropTargets';

const categories: ChannelDropTargetRect[] = [
  {
    key: {type: 'category', id: 'general'},
    accepts: ['channel', 'category'],
    top: 100,
    height: 180,
  },
  {
    key: {type: 'category', id: 'default'},
    accepts: 'channel',
    top: 300,
    height: 24,
  },
  {
    key: {type: 'category', id: 'events'},
    accepts: ['channel', 'category'],
    top: 340,
    height: 120,
  },
];

const generalChannels: ChannelDropTargetRect[] = [
  {
    key: {type: 'channel', id: 'welcome'},
    accepts: 'channel',
    top: 130,
    height: 40,
  },
  {
    key: {type: 'channel', id: 'frontend'},
    accepts: 'channel',
    top: 175,
    height: 40,
  },
];

const targets = [...categories, ...generalChannels];

describe('channelDragItemKey / isSameChannelDragItem', () => {
  it('identifica items por tipo e id', () => {
    expect(channelDragItemKey({type: 'channel', id: 'frontend'})).toBe(
      'channel:frontend',
    );
    expect(
      isSameChannelDragItem(
        {type: 'channel', id: 'frontend'},
        {type: 'channel', id: 'frontend'},
      ),
    ).toBe(true);
    expect(
      isSameChannelDragItem(
        {type: 'channel', id: 'frontend'},
        {type: 'category', id: 'frontend'},
      ),
    ).toBe(false);
    expect(isSameChannelDragItem(null, undefined)).toBe(false);
  });
});

describe('acceptsChannelDragItem', () => {
  it('acepta todo si no hay filtro y respeta listas o tipos sueltos', () => {
    expect(
      acceptsChannelDragItem(
        {key: {type: 'channel', id: 'a'}, top: 0, height: 10},
        'category',
      ),
    ).toBe(true);
    expect(
      acceptsChannelDragItem(
        {
          key: {type: 'category', id: 'a'},
          accepts: 'channel',
          top: 0,
          height: 10,
        },
        'category',
      ),
    ).toBe(false);
    expect(
      acceptsChannelDragItem(
        {
          key: {type: 'category', id: 'a'},
          accepts: ['channel', 'category'],
          top: 0,
          height: 10,
        },
        'category',
      ),
    ).toBe(true);
  });
});

describe('resolveChannelDropTarget', () => {
  it('prioriza el canal bajo el puntero sobre la categoría que lo contiene', () => {
    expect(
      resolveChannelDropTarget(140, targets, {type: 'channel', id: 'otro'}),
    ).toEqual({target: {type: 'channel', id: 'welcome'}, position: 'before'});
  });

  it('decide antes/después según el punto medio del canal', () => {
    expect(
      resolveChannelDropTarget(200, targets, {type: 'channel', id: 'otro'}),
    ).toEqual({target: {type: 'channel', id: 'frontend'}, position: 'after'});
  });

  it('ignora el target del propio item arrastrado', () => {
    expect(
      resolveChannelDropTarget(200, targets, {type: 'channel', id: 'frontend'}),
    ).toEqual({target: {type: 'category', id: 'general'}, position: 'after'});
  });

  it('cae a la categoría cuando el puntero está en el header o un hueco', () => {
    expect(
      resolveChannelDropTarget(310, targets, {type: 'channel', id: 'nuevo'}),
    ).toEqual({target: {type: 'category', id: 'default'}, position: 'before'});
    expect(
      resolveChannelDropTarget(230, targets, {type: 'channel', id: 'nuevo'}),
    ).toEqual({target: {type: 'category', id: 'general'}, position: 'after'});
  });

  it('mueve categorías con la posición relativa al punto medio', () => {
    expect(
      resolveChannelDropTarget(360, targets, {type: 'category', id: 'general'}),
    ).toEqual({target: {type: 'category', id: 'events'}, position: 'before'});
    expect(
      resolveChannelDropTarget(430, targets, {type: 'category', id: 'general'}),
    ).toEqual({target: {type: 'category', id: 'events'}, position: 'after'});
  });

  it('descarta targets que no aceptan el tipo arrastrado', () => {
    expect(
      resolveChannelDropTarget(310, targets, {type: 'category', id: 'general'}),
    ).toBeNull();
    expect(
      resolveChannelDropTarget(200, targets, {type: 'category', id: 'events'}),
    ).toEqual({target: {type: 'category', id: 'general'}, position: 'after'});
  });

  it('devuelve null cuando el puntero queda fuera de todos los targets', () => {
    expect(
      resolveChannelDropTarget(40, targets, {type: 'channel', id: 'nuevo'}),
    ).toBeNull();
    expect(
      resolveChannelDropTarget(500, targets, {type: 'channel', id: 'nuevo'}),
    ).toBeNull();
  });
});
