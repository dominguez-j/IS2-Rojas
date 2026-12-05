declare module 'emoji-datasource/emoji.json' {
  export type EmojiDatasourceEntry = {
    unified: string;
    short_name: string;
    short_names: string[];
    name: string;
    category: string;
    /** Orden oficial de Unicode dentro del catálogo (el archivo viene ordenado por codepoint). */
    sort_order: number;
  };

  const data: EmojiDatasourceEntry[];
  export default data;
}
