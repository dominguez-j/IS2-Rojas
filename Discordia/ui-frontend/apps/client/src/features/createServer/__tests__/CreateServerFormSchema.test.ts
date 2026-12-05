import {CreateServerFormSchema} from '../model/CreateServerForm';

describe('CreateServerFormSchema', () => {
  it.each([{}, {name: ''}])('rechaza el nombre ausente o vacío: %j', input => {
    const result = CreateServerFormSchema.safeParse(input);
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.error.issues[0]?.path).toEqual(['name']);
    }
  });

  it.each([1, 100])(
    'acepta un nombre de %i caracteres sin descripción',
    length => {
      expect(CreateServerFormSchema.parse({name: 'a'.repeat(length)})).toEqual({
        name: 'a'.repeat(length),
      });
    },
  );

  it('rechaza un nombre de 101 caracteres', () => {
    const result = CreateServerFormSchema.safeParse({name: 'a'.repeat(101)});
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.error.issues).toEqual(
        expect.arrayContaining([
          expect.objectContaining({
            path: ['name'],
            message:
              'El nombre del servidor no puede superar los 100 caracteres',
          }),
        ]),
      );
    }
  });

  it.each(['', 'd'.repeat(1024)])(
    'acepta una descripción dentro del límite',
    description => {
      expect(
        CreateServerFormSchema.safeParse({name: 'Devs', description}).success,
      ).toBe(true);
    },
  );

  it('rechaza una descripción de 1025 caracteres', () => {
    const result = CreateServerFormSchema.safeParse({
      name: 'Devs',
      description: 'd'.repeat(1025),
    });
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.error.issues[0]?.path).toEqual(['description']);
    }
  });

  it.each(['   ', '\t\n'])(
    'rechaza un nombre compuesto solo por espacios: %j',
    name => {
      expect(CreateServerFormSchema.safeParse({name}).success).toBe(false);
    },
  );

  it('recorta el nombre antes de validar su longitud', () => {
    expect(
      CreateServerFormSchema.parse({name: `  ${'a'.repeat(100)}  `}).name,
    ).toBe('a'.repeat(100));
  });
});
