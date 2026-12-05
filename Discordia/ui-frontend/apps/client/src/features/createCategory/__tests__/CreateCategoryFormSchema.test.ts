import {CreateCategoryFormSchema} from '../model/CreateCategoryForm';

describe('CreateCategoryFormSchema', () => {
  it('acepta un nombre válido', () => {
    const result = CreateCategoryFormSchema.safeParse({name: 'general'});
    expect(result.success).toBe(true);
  });

  it('recorta los espacios alrededor del nombre', () => {
    expect(
      CreateCategoryFormSchema.parse({name: `  ${'a'.repeat(10)}  `}).name,
    ).toBe('a'.repeat(10));
  });

  it('rechaza el nombre vacío', () => {
    expect(CreateCategoryFormSchema.safeParse({name: ''}).success).toBe(false);
  });

  it('rechaza un nombre demasiado largo', () => {
    expect(
      CreateCategoryFormSchema.safeParse({name: 'a'.repeat(31)}).success,
    ).toBe(false);
  });
});
