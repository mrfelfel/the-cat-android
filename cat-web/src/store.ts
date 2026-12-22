/* Tiny external stores. The account and config change on every native push;
   keeping them out of App's state means a push repaints only the components
   that actually read them instead of the whole page tree. */
import { useSyncExternalStore } from 'react';

type Listener = () => void;

export type Store<T> = {
  get(): T;
  set(v: T): void;
  subscribe(l: Listener): () => void;
};

export function createStore<T>(initial: T): Store<T> {
  let value = initial;
  const listeners = new Set<Listener>();
  return {
    get: () => value,
    set(v) {
      if (Object.is(v, value)) return;
      value = v;
      listeners.forEach((l) => l());
    },
    subscribe(l) {
      listeners.add(l);
      return () => { listeners.delete(l); };
    },
  };
}

export const account = createStore<any>({});
export const config = createStore<any>(null);
export const auth = createStore<{ ready: boolean; authed: boolean; error: string | null }>({
  ready: false, authed: false, error: null,
});

export function useAccount<T = any>(): T {
  return useSyncExternalStore(account.subscribe, account.get, account.get);
}

export function useConfig<T = any>(): T {
  return useSyncExternalStore(config.subscribe, config.get, config.get);
}

export function useAuth() {
  return useSyncExternalStore(auth.subscribe, auth.get, auth.get);
}
