# Light client (debug builds only)

Lets a debug build read and write the network without going through an RPC server. Off by default, switched
in the debug menu, and absent from release builds.

- `rust/` links [`truapi-provider`](https://github.com/paritytech/trinity-user-agents) (MIT AND Apache-2.0) at a pinned commit.
- `src/main/generated` is its Kotlin interface, generated with `uniffi-bindgen` from the same commit. Regenerate both together.
- `DetachedWebSocket`, `ProviderWebSocket`, `LightClientStorage` and the state saver come from the Android host in that repository.
- `assets/light-client` holds the signed description of the Polkadot network from the Polkadot Community Foundation and the chain
  specs it names. The library checks the signature and every digest.
