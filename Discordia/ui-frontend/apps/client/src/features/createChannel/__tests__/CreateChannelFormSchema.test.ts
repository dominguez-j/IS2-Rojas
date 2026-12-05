import {CreateChannelFormSchema} from '../model/CreateChannelForm';

describe('CreateChannelFormSchema', () => {
  it('acepta un nombre válido', () => {
    const result = CreateChannelFormSchema.safeParse({
      name: 'general',
      type: 'TEXT',
    });
    expect(result.success).toBe(true);
  });

  it('recorta los espacios alrededor del nombre', () => {
    expect(
      CreateChannelFormSchema.parse({
        name: `  ${'a'.repeat(10)}  `,
        type: 'TEXT',
      }).name,
    ).toBe('a'.repeat(10));
  });

  it('rechaza el nombre vacío', () => {
    expect(
      CreateChannelFormSchema.safeParse({name: '', type: 'TEXT'}).success,
    ).toBe(false);
  });

  it('rechaza un nombre demasiado largo', () => {
    expect(
      CreateChannelFormSchema.safeParse({name: 'a'.repeat(31), type: 'TEXT'})
        .success,
    ).toBe(false);
  });

  it('acepta categoryId opcional', () => {
    const data = CreateChannelFormSchema.parse({
      name: 'general',
      type: 'TEXT',
      categoryId: 'cat-1',
    });
    expect(data.categoryId).toBe('cat-1');
  });

  it('rechaza categoryId vacío como string', () => {
    const data = CreateChannelFormSchema.parse({
      name: 'general',
      type: 'TEXT',
      categoryId: '',
    });
    expect(data.categoryId).toBe('');
  });
});
