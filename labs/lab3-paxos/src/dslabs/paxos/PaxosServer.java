package dslabs.paxos;

import static dslabs.paxos.AcceptTimer.ACCEPT_MILLIS;
import static dslabs.paxos.HeartBeatTimer.HEARTBEAT_MILLIS;
import static dslabs.paxos.PrepareTimer.PREPARE_MILLIS;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.google.common.collect.SetMultimap;
import dslabs.atmostonce.AMOApplication;
import dslabs.atmostonce.AMOCommand;
import dslabs.atmostonce.AMOResult;
import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Command;
import dslabs.framework.Message;
import dslabs.framework.Node;
import dslabs.framework.Result;
import java.util.HashMap;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public class PaxosServer extends Node {
  /** All servers in the Paxos group, including this one. */
  private final Address[] servers;

  // Your code here...
  private Application app;
  private Map<Integer, LogEntry> log = new HashMap<>();
  private boolean isLeader = false;
  private Ballot promisedBallot = new Ballot(-1, null);
  private Map<Integer, LogEntry> accepted = new HashMap<>();
  private Multimap<Integer, Address> acceptResponses = HashMultimap.create();

  /**
   * The slot number of the next log entry to be chosen.
   * AKA the left pointer of our window.
   */
  private int slotOut = 1;

  /**
   * The slot number of the next log entry to be proposed.
   * AKA the right pointer of our window.
   */
  private int slotIn = 1;


  /* -----------------------------------------------------------------------------------------------
   *  Construction and Initialization
   * ---------------------------------------------------------------------------------------------*/
  public PaxosServer(Address address, Address[] servers, Application app) {
    super(address);
    this.servers = servers;

    // Your code here...
    this.app = new AMOApplication<>(app);
  }

  @Override
  public void init() {
    // Your code here...
    if (address().equals(servers[0])) {
      isLeader = true;
      promisedBallot = new Ballot(0, address());
      if (1 == servers.length) return;
      send(new HeartBeat(promisedBallot, slotOut), address());
      set(new HeartBeatTimer(), HEARTBEAT_MILLIS);
    }
  }

  /* -----------------------------------------------------------------------------------------------
   *  Interface Methods
   *
   *  Be sure to implement the following methods correctly. The test code uses them to check
   *  correctness more efficiently.
   * ---------------------------------------------------------------------------------------------*/

  /**
   * Return the status of a given slot in the server's local log.
   *
   * <p>If this server has garbage-collected this slot, it should return {@link
   * PaxosLogSlotStatus#CLEARED} even if it has previously accepted or chosen command for this slot.
   * If this server has both accepted and chosen a command for this slot, it should return {@link
   * PaxosLogSlotStatus#CHOSEN}.
   *
   * <p>Log slots are numbered starting with 1.
   *
   * @param logSlotNum the index of the log slot
   * @return the slot's status
   * @see PaxosLogSlotStatus
   */
  public PaxosLogSlotStatus status(int logSlotNum) {
    // Your code here...
    if (null == this.log.get(logSlotNum)) {
      return PaxosLogSlotStatus.EMPTY;
    }
    return this.log.get(logSlotNum).status();
  }

  /**
   * Return the command associated with a given slot in the server's local log.
   *
   * <p>If the slot has status {@link PaxosLogSlotStatus#CLEARED} or {@link
   * PaxosLogSlotStatus#EMPTY}, this method should return {@code null}. Otherwise, return the
   * command this server has chosen or accepted, according to {@link PaxosServer#status}.
   *
   * <p>If clients wrapped commands in {@link dslabs.atmostonce.AMOCommand}, this method should
   * unwrap them before returning.
   *
   * <p>Log slots are numbered starting with 1.
   *
   * @param logSlotNum the index of the log slot
   * @return the slot's contents or {@code null}
   * @see PaxosLogSlotStatus
   */
  public Command command(int logSlotNum) {
    // Your code here...
    if (null == this.log.get(logSlotNum)
        || this.log.get(logSlotNum).status() == PaxosLogSlotStatus.CLEARED
        || this.log.get(logSlotNum).status() == PaxosLogSlotStatus.EMPTY) {
      return null;
    }

    Command command = this.log.get(logSlotNum).command();
    if (command instanceof AMOCommand) {
      return ((AMOCommand) command).command();
    }

    return command;
  }

  /**
   * Return the index of the first non-cleared slot in the server's local log. The first non-cleared
   * slot is the first slot which has not yet been garbage-collected. By default, the first
   * non-cleared slot is 1.
   *
   * <p>Log slots are numbered starting with 1.
   *
   * @return the index in the log
   * @see PaxosLogSlotStatus
   */
  public int firstNonCleared() {
    // Your code here...
    for (int i = 1; i <= this.log.size(); i++) {
      LogEntry logEntry = this.log.get(i);
      if (null != logEntry && PaxosLogSlotStatus.CLEARED != logEntry.status()) {
        return i;
      }
    }

    return 1;
  }

  /**
   * Return the index of the last non-empty slot in the server's local log, according to the defined
   * states in {@link PaxosLogSlotStatus}. If there are no non-empty slots in the log, this method
   * should return 0.
   *
   * <p>Log slots are numbered starting with 1.
   *
   * @return the index in the log
   * @see PaxosLogSlotStatus
   */
  public int lastNonEmpty() {
    // Your code here...
    for (int i = this.log.size(); i > 0; i--) {
      LogEntry logEntry = this.log.get(i);
      if (null != logEntry && PaxosLogSlotStatus.EMPTY != logEntry.status()) {
        return i;
      }
    }

    return 0;
  }

  /* -----------------------------------------------------------------------------------------------
   *  Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void handlePaxosRequest(PaxosRequest m, Address sender) {
    // Your code here...
    if (!senderIsClient(sender) || !isLeader) {
      return;
    }

    if (this.isLeader) {
      Accept accept = new Accept(this.promisedBallot, this.slotIn, m.command());
      broadcastMessage(accept);
      set(new AcceptTimer(accept), ACCEPT_MILLIS);
    }
    else {
      Prepare prepare = new Prepare(this.promisedBallot);
      broadcastMessage(prepare);
      set(new PrepareTimer(prepare), PREPARE_MILLIS);
    }
  }

  // Your code here...
  private void handlePrepare(Prepare m, Address sender) {
    if (m.ballot().compareTo(promisedBallot) > 0) {
      promisedBallot = m.ballot();
      sendLocal(new PrepareResponse(promisedBallot, this.log));
    }
  }

  private void handlePrepareResponse(PrepareResponse m, Address sender) {
    if (m.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

//    if (m.ballot().compareTo(LastAccepted.ballot()) > 0) {
//      LastAccepted = new AcceptResponse(m.ballot(), 1, m.log().get(1).command());
//    }

    //if majority then broadcast 2a
  }

  private void handleAccept(Accept m, Address sender) {
    if (m.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

//    if (null == this.LastAccepted
//        || m.ballot().compareTo(LastAccepted.ballot()) > 0) {
//      LastAccepted = new AcceptResponse(m.ballot(), 1, m.command());
//    }

    LogEntry logEntry = this.log.get(m.slot());
    if (null == logEntry || logEntry.status() == PaxosLogSlotStatus.EMPTY) {
      logEntry = new LogEntry(m.ballot(), PaxosLogSlotStatus.ACCEPTED, m.command());
      this.log.put(m.slot(), logEntry);
    }
  }

  private void handleAcceptResponse(AcceptResponse m, Address sender) {
    if (m.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

//    if (m.ballot().compareTo(LastAccepted.ballot()) > 0) {
//      LastAccepted = new AcceptResponse(m.ballot(), 1, m.command());
//    }
  }

  private void handleHeartBeat(HeartBeat m, Address sender) {
    if (senderIsClient(sender)) {
      return;
    }
  }




  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private void onPaxosRequestTimer(PaxosRequestTimer t) {
    // Your code here...
  }

  private void onHeartBeatCheckTimer(HeartBeatCheckTimer t) {
    // Your code here...
  }

  private void onAcceptTimer(AcceptTimer t) {
    // Your code here...
  }

  private void onHeartBeatTimer(HeartBeatTimer t) {
    // Your code here...
    send(new HeartBeat(promisedBallot, slotOut), address());
    set(new HeartBeatTimer(), HEARTBEAT_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private boolean senderIsClient(Address sender) {
    for (Address server : this.servers) {
      if (server.equals(sender)) {
        return false;
      }
    }

    return true;
  }

  private void broadcastMessage(Message message) {
    for (Address server : this.servers) {
      if (address().equals(server)) {
        sendLocal(message);
      }
      else {
        send(message, server);
      }
    }
  }

  private void sendLocal(Message message) {
    if (message instanceof Prepare) {
      sendLocal((Prepare) message);
    }
    else if (message instanceof PrepareResponse) {
      sendLocal((PrepareResponse) message);
    }
    else if (message instanceof Accept) {
      sendLocal((Accept) message);
    }
    else if (message instanceof AcceptResponse) {
      sendLocal((AcceptResponse) message);
    }
  }

  private void sendLocal(Prepare prepare) {
    if (prepare.ballot().compareTo(promisedBallot) > 0) {
      promisedBallot = prepare.ballot();
      sendLocal(new PrepareResponse(promisedBallot, this.log));
    }
  }

  private void sendLocal(PrepareResponse prepareResponse) {
    if (prepareResponse.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

//    if (prepareResponse.ballot().compareTo(LastAccepted.ballot()) > 0) {
//      LastAccepted = new AcceptResponse(prepareResponse.ballot(), 1, prepareResponse.log().get(1).command());
//    }
  }

  private void sendLocal(Accept accept) {
    if (accept.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

    LogEntry logEntry = this.log.get(accept.slot());
    if (null == logEntry || logEntry.status() == PaxosLogSlotStatus.EMPTY) {
      logEntry = new LogEntry(accept.ballot(), PaxosLogSlotStatus.ACCEPTED, accept.command());
      this.log.put(accept.slot(), logEntry);
    }
    else if (logEntry.status() == PaxosLogSlotStatus.ACCEPTED) {
      logEntry = new LogEntry(accept.ballot(), PaxosLogSlotStatus.ACCEPTED, accept.command());
      this.log.put(accept.slot(), logEntry);
    }
    else if (logEntry.status() == PaxosLogSlotStatus.CHOSEN) {
      return;
    }

    sendLocal(new AcceptResponse(accept.ballot(), accept.slot(), accept.command()));
  }

  private void sendLocal(AcceptResponse acceptResponse) {
    if (acceptResponse.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

    acceptResponses.put(acceptResponse.slot(), address());
    if (acceptResponses.get(acceptResponse.slot()).size() > servers.length / 2) {
      log.put(acceptResponse.slot(),
          new LogEntry(acceptResponse.ballot(),
              PaxosLogSlotStatus.CHOSEN, acceptResponse.command()));
      slotIn++;
      while (slotOut < slotIn && log.get(slotOut).status() == PaxosLogSlotStatus.CHOSEN) {
        AMOCommand command = (AMOCommand) log.get(slotOut).command();
        Result result = app.execute(command);
        send(new PaxosReply((AMOResult) result), command.address());
        slotOut++;
      }
    }
  }

  @Data
  public static class Ballot implements Comparable<Ballot> {
    private final int num;
    private final Address address;
    @Override
    public int compareTo(Ballot ballot) {
      if (num != ballot.num) {
        return Integer.compare(num, ballot.num);
      }
      return address.compareTo(ballot.address);
    }
  }

  @Data
  public static class LogEntry {
    private final Ballot ballot;
    private final PaxosLogSlotStatus status;
    private final Command command;
  }
}
