export interface Mapper<Input, Output> {
  map(input: Input): Output;
}

export function identityMapper<Value>(): Mapper<Value, Value> {
  return {map: value => value};
}
