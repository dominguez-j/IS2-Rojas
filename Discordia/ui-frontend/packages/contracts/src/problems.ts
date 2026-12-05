export type ProblemDetail = {
  type: string;
  title: string;
  status: number;
  detail: string;
  instance: string;
  timestamp: string;
};

export type GatewayErrorBody = {
  error: string;
};
