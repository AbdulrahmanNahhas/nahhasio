import postgres from "postgres";

export type Sql = postgres.Sql<{ calendarDate: string }>;

export function openFixtureDatabase(host: string, port: number, username: string): Sql {
  return postgres({
    host,
    port,
    username,
    database: "nahhasio_test_rust_migrations",
    connection: { default_transaction_read_only: true },
    max: 4,
    onnotice: () => {},
    // Keep numeric/date columns as strings so scores like `8.0` survive the round trip and
    // `date` columns stay calendar dates instead of becoming timezone-shifted Date objects.
    types: {
      calendarDate: {
        to: 1082,
        from: [1082],
        serialize: (value: string) => value,
        parse: (value: string) => value,
      },
    },
    transform: { undefined: null },
  });
}
