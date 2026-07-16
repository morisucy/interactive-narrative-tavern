package com.intavern.testconsole;

public enum BrowserModelProvider {
  OLLAMA(11434),
  LM_STUDIO(1234);

  private final int port;

  BrowserModelProvider(int port) {
    this.port = port;
  }

  public int port() {
    return port;
  }
}
