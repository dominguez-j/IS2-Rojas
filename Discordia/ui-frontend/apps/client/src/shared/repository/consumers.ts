import type {ObservableInput} from 'rxjs';

export interface Consumer<Input, Output> {
  consume(input: Input): ObservableInput<Output>;
}
