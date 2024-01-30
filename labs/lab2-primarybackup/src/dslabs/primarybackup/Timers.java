package dslabs.primarybackup;

import dslabs.framework.Address;
import dslabs.framework.Command;
import dslabs.framework.Timer;
import lombok.Data;

@Data
final class PingCheckTimer implements Timer {
  static final int PING_CHECK_MILLIS = 100;
}

@Data
final class PingTimer implements Timer {
  static final int PING_MILLIS = 25;
}

@Data
final class ClientTimer implements Timer {
  static final int CLIENT_RETRY_MILLIS = 100;

  // Your code here...
  private final Command command;
}

// Your code here...
@Data
final class PrimaryTimer implements Timer {
  static final int PRIMARY_MILLIS = 100;
  private final Command command;
}

@Data
final class ForwardedRequestTimer implements Timer {
  static final int FORWARDED_REQUEST_MILLIS = 25;
  private final Command command;
  private final Address sender;
}

@Data
final class StateTransferTimer implements Timer {
  static final int STATE_TRANSFER_MILLIS = 100;
}
