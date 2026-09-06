public final class InMemoryCredentialStore: CredentialStore, @unchecked Sendable {
    private var stored: Credentials?

    public init(initial: Credentials? = nil) {
        self.stored = initial
    }

    public func load() -> Credentials? { stored }
    public func save(_ credentials: Credentials) throws { stored = credentials }
    public func clear() { stored = nil }
}
