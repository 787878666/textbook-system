export function createLatestGate() {
  let latest = 0
  return {
    begin() {
      const token = ++latest
      return () => token === latest
    }
  }
}

export function createKeyedSingleFlight(onChange = () => {}) {
  const active = new Set()
  return {
    isBusy(key) {
      return active.has(key)
    },
    async run(key, task) {
      if (active.has(key)) return { started: false, value: undefined }
      active.add(key)
      onChange(new Set(active))
      try {
        return { started: true, value: await task() }
      } finally {
        active.delete(key)
        onChange(new Set(active))
      }
    }
  }
}
