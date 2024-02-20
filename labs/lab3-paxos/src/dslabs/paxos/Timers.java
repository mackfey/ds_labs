package dslabs.paxos;

import dslabs.framework.Command;
import dslabs.framework.Timer;
import dslabs.paxos.PaxosServer.Ballot;
import lombok.Data;

@Data
final class ClientTimer implements Timer {
  static final int CLIENT_RETRY_MILLIS = 100;

  // Your code here...
  private final PaxosRequest request;
}

// Your code here...

@Data
final class HeartBeatTimer implements Timer {
  static final int HEARTBEAT_MILLIS = 25;
}

@Data
final class HeartBeatCheckTimer implements Timer {
  static final int HEARTBEAT_CHECK_MILLIS = 100;
  private final Ballot ballot;
}

@Data
final class PaxosRequestTimer implements Timer {
  static final int PAXOS_REQUEST_MILLIS = 100;
  private final PaxosRequest request;
}

@Data
final class PrepareTimer implements Timer {
  static final int PREPARE_MILLIS = 100;
  private final Prepare prepare;
}

@Data
final class AcceptTimer implements Timer {
  static final int ACCEPT_MILLIS = 100;
  private final Accept accept;
}

@Data
final class ElectionTimer implements Timer {
  static final int ELECTION_MILLIS = 400;
}
