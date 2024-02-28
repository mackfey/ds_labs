package dslabs.paxos;

// Your code here...

import dslabs.framework.Command;
import dslabs.framework.Message;
import dslabs.paxos.PaxosServer.Ballot;
import dslabs.paxos.PaxosServer.LogEntry;
import java.util.Map;
import lombok.Data;

@Data
class HeartBeat implements Message {
  private final Ballot ballot;
  private final int slotOut;
  private final Map<Integer, LogEntry> log;
}

@Data
class Prepare implements Message {
  private final Ballot ballot;
}

@Data
class PrepareResponse implements Message {
  private final Ballot ballot;
  private final Map<Integer, LogEntry> log;
}

@Data
class Accept implements Message {
  private final Ballot ballot;
  private final int slot;
  private final Command command;
  private final Map<Integer, LogEntry> log;
}

@Data
class AcceptResponse implements Message {
  private final Ballot ballot;
  private final int slot;
  private final Command command;
  private final Map<Integer, LogEntry> log;
}
