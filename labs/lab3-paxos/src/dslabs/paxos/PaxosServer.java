package dslabs.paxos;

import static dslabs.paxos.AcceptTimer.ACCEPT_MILLIS;
import static dslabs.paxos.ElectionTimer.ELECTION_MILLIS;
import static dslabs.paxos.HeartBeatCheckTimer.HEARTBEAT_CHECK_MILLIS;
import static dslabs.paxos.HeartBeatTimer.HEARTBEAT_MILLIS;
import static dslabs.paxos.PrepareTimer.PREPARE_MILLIS;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import dslabs.atmostonce.AMOApplication;
import dslabs.atmostonce.AMOCommand;
import dslabs.atmostonce.AMOResult;
import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Command;
import dslabs.framework.Message;
import dslabs.framework.Node;
import dslabs.framework.Result;
import java.io.Serializable;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.extern.java.Log;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Log
public class PaxosServer extends Node {
  /** All servers in the Paxos group, including this one. */
  private final Address[] servers;

  // Your code here...
  private Application app;
  private Map<Integer, LogEntry> log = new HashMap<>();
  private Map<Address, PrepareResponse> votes = new HashMap<>();

  private Ballot promisedBallot = new Ballot(-1, null);
  private Multimap<Integer, Address> acceptResponses = HashMultimap.create();

  private Map<Command, Boolean> commandSet = new HashMap<>();
  private Map<Command, Long> commandTimestamp = new HashMap<>();
  private Set heartBeats = new HashSet();
  private int electionLock = 0;

  /** The slot number of the next log entry to be chosen. AKA the left pointer of our window. */
  private int slotOut = 1;

  /** The slot number of the next log entry to be proposed. AKA the right pointer of our window. */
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
    Ballot ballot = new Ballot(0, address());
    Prepare prepare = new Prepare(ballot);
    LOG.fine(
        String.format(
            "Server %s is starting an election with ballot %s at time %s",
            address(), ballot, System.currentTimeMillis()));
    broadcastMessage(prepare, servers);
    set(new PrepareTimer(prepare), PREPARE_MILLIS);
    set(new HeartBeatCheckTimer(ballot), HEARTBEAT_CHECK_MILLIS);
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
    if (null == log.get(logSlotNum) && logSlotNum < slotOut) {
      return PaxosLogSlotStatus.CLEARED;
    } else if (null == log.get(logSlotNum)) {
      return PaxosLogSlotStatus.EMPTY;
    }
    return log.get(logSlotNum).status();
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
    if (status(logSlotNum) == PaxosLogSlotStatus.CLEARED
        || status(logSlotNum) == PaxosLogSlotStatus.EMPTY) {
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
    return slotOut;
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
    if (log.isEmpty()) return 0;

    return Collections.max(log.keySet());
  }

  /* -----------------------------------------------------------------------------------------------
   *  Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void handlePaxosRequest(PaxosRequest m, Address sender) {
    // Your code here...
    if (!senderIsClient(sender) || !iAmLeader()) {
      return;
    }

    if (iAmLeader()) {
      if (commandSet.containsKey(m.command())) {
        if (!commandSet.get(m.command())) return;
        Result result = app.execute(m.command());
        send(new PaxosReply((AMOResult) result), m.command().address());
        return;
      }
      if (!commandTimestamp.containsKey(m.command())) {
        LOG.fine(
            String.format(
                "Server %s is leader at time %s, proposing command %s at slot %s with ballot %s",
                address(), System.currentTimeMillis(), m.command(), slotIn, promisedBallot));
        commandTimestamp.put(m.command(), System.currentTimeMillis());
      }
      Accept accept = new Accept(promisedBallot, slotIn, m.command(), log);
      commandSet.put(m.command(), false);
      slotIn++;
      Address[] remainingServers =
          Arrays.stream(servers)
              .filter(address -> !acceptResponses.get(slotIn).contains(address))
              .toArray(Address[]::new);
      broadcastMessage(accept, remainingServers);
      set(new AcceptTimer(accept), ACCEPT_MILLIS);
    }
  }

  // Your code here...
  private void handlePrepare(Prepare m, Address sender) {
    handleP1aHelper(m, sender);
  }

  private void handlePrepareResponse(PrepareResponse m, Address sender) {
    handleP1bHelper(m, sender);
  }

  private void handleAccept(Accept m, Address sender) {
    handleP2aHelper(m, sender);
  }

  private void handleAcceptResponse(AcceptResponse m, Address sender) {
    handleP2bHelper(m, sender);
  }

  private void handleHeartBeat(HeartBeat m, Address sender) {
    if (senderIsClient(sender) || m.ballot().compareTo(promisedBallot) < 0) {
      return;
    }
    if (m.ballot().compareTo(promisedBallot) > 0) {
      promisedBallot = m.ballot();
      votes.clear();
      LOG.fine(
          String.format(
              "Server %s has higher ballot %s at time %s, server %s is stepping down until %s with"
                  + " electionLock %s",
              sender,
              m.ballot(),
              System.currentTimeMillis(),
              address(),
              (System.currentTimeMillis() + ELECTION_MILLIS),
              electionLock));
      set(new ElectionTimer(), ELECTION_MILLIS);
      set(new HeartBeatCheckTimer(promisedBallot), HEARTBEAT_CHECK_MILLIS);
    }
    heartBeats.add(sender);
    mergeLogs(m.log());
    slotIn = lastNonEmpty() + 1;
  }

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private void onHeartBeatTimer(HeartBeatTimer t) {
    // Your code here...
    if (!iAmLeader()) return;

    broadcastMessage(new HeartBeat(promisedBallot, slotOut, log), servers);
    set(t, HEARTBEAT_MILLIS);
  }

  private void onHeartBeatCheckTimer(HeartBeatCheckTimer t) {
    // Your code here...
    if (iAmLeader() || address().compareTo(leader()) == 0) return;

    if (!electionLock() && !heartBeats.contains(leader())) {
      votes.clear();
      Ballot ballot = new Ballot(promisedBallot.num + 1, address());
      Prepare prepare = new Prepare(ballot);
      LOG.fine(
          String.format(
              "Server %s is starting an election with ballot %s at time %s, heartbeat ballot %s",
              address(), ballot, System.currentTimeMillis(), t.ballot()));
      broadcastMessage(prepare, servers);
      set(new PrepareTimer(prepare), ACCEPT_MILLIS);
    }

    heartBeats.clear();
    set(t, HEARTBEAT_CHECK_MILLIS);
  }

  private void onPrepareTimer(PrepareTimer t) {
    // Your code here...
    LOG.fine(
        String.format(
            "Prepare timer triggered: %s, %s", t.prepare().ballot(), System.currentTimeMillis()));
    if (t.prepare().ballot().compareTo(promisedBallot) != 0
        || !address().equals(t.prepare().ballot().address)
        || iAmLeader()
        || electionLock()) return;

    Address[] remainingServers =
        Arrays.stream(servers)
            .filter(address -> !votes.containsKey(address))
            .toArray(Address[]::new);

    LOG.fine(
        String.format(
            "Server %s still trying to become leader, broadcasting to %s at time %s",
            address(), Arrays.toString(remainingServers), System.currentTimeMillis()));
    broadcastMessage(t.prepare(), remainingServers);
    set(t, PREPARE_MILLIS);
  }

  private void onAcceptTimer(AcceptTimer t) {
    LOG.fine(
        String.format(
            "Accept timer triggered: %s, %s, %s",
            t.accept().ballot(), t.accept().slot(), t.accept().command()));
    // Your code here...
    if (!iAmLeader() || status(t.accept().slot()) == PaxosLogSlotStatus.CHOSEN) return;

    Address[] remainingServers =
        Arrays.stream(servers)
            .filter(address -> !acceptResponses.get(t.accept().slot()).contains(address))
            .toArray(Address[]::new);

    LOG.fine(
        String.format(
            "Server %s still leader, broadcasting to %s at time %s",
            address(), Arrays.toString(remainingServers), System.currentTimeMillis()));
    broadcastMessage(t.accept(), remainingServers);
    set(t, ACCEPT_MILLIS);
  }

  private void onElectionTimer(ElectionTimer t) {
    // Your code here...
    if (electionLock()) {
      electionLock--;
      LOG.fine(
          String.format(
              "Server %s Election timer triggered: %s, lock counter: %s",
              address(), t, electionLock));
    }
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private Address[] remainingBroadcast(Set<Address> received) {
    Set<Address> remaining = new HashSet<>(Arrays.asList(servers));
    remaining.removeAll(received);
    return remaining.toArray(new Address[0]);
  }

  private boolean electionLock() {
    return electionLock > 0;
  }

  private Address leader() {
    return promisedBallot.address();
  }

  private boolean iAmLeader() {
    return address().compareTo(leader()) == 0 && votes.size() > servers.length / 2;
  }

  private boolean senderIsClient(Address sender) {
    for (Address server : this.servers) {
      if (server.equals(sender)) {
        return false;
      }
    }

    return true;
  }

  private void broadcastMessage(Message message, Address... addresses) {
    for (Address server : addresses) {
      sendWrapper(message, server);
    }
  }

  private void sendWrapper(Message message, Address address) {
    if (address().equals(address)) {
      sendLocal(message);
    } else {
      send(message, address);
    }
  }

  private void mergeSlot(LogEntry logEntry, int slot) {
    LogEntry leaderLogEntry = log.get(slot);

    if (null == leaderLogEntry) {
      log.put(slot, logEntry);
    } else if (leaderLogEntry.status() == PaxosLogSlotStatus.ACCEPTED) {
      if (logEntry.status() == PaxosLogSlotStatus.CHOSEN) {
        log.put(slot, logEntry);
      } else if (logEntry.status() == PaxosLogSlotStatus.ACCEPTED
          && logEntry.ballot().compareTo(leaderLogEntry.ballot()) > 0) {
        log.put(slot, logEntry);
      }
    } // else leader entry is chosen, do nothing
  }

  private void mergeLogs(Map<Integer, LogEntry> log) {
    for (Map.Entry<Integer, LogEntry> entry : log.entrySet()) {
      mergeSlot(entry.getValue(), entry.getKey());
    }
  }

  private void sendLocal(Message message) {
    if (message instanceof Prepare) {
      sendLocal((Prepare) message);
    } else if (message instanceof PrepareResponse) {
      sendLocal((PrepareResponse) message);
    } else if (message instanceof Accept) {
      sendLocal((Accept) message);
    } else if (message instanceof AcceptResponse) {
      sendLocal((AcceptResponse) message);
    }
  }

  private void handleP1aHelper(Prepare p1a, Address sender) {
    if (p1a.ballot().compareTo(promisedBallot) > 0) {
      promisedBallot = p1a.ballot();
      votes.clear();
      sendWrapper(new PrepareResponse(promisedBallot, log), sender);

      if (address().equals(sender)) return;
      electionLock++;
      LOG.fine(
          String.format(
              "Server %s has higher ballot %s at time %s, server %s is stepping down until %s with"
                  + " electionLock %s",
              sender,
              p1a.ballot(),
              System.currentTimeMillis(),
              address(),
              (System.currentTimeMillis() + ELECTION_MILLIS),
              electionLock));
      set(new ElectionTimer(), ELECTION_MILLIS);
      set(new HeartBeatCheckTimer(promisedBallot), HEARTBEAT_CHECK_MILLIS);
    }
  }

  private void sendLocal(Prepare p1a) {
    handleP1aHelper(p1a, address());
  }

  private void handleP1bHelper(PrepareResponse p1b, Address sender) {
    if (p1b.ballot().compareTo(promisedBallot) != 0) {
      if (p1b.ballot().compareTo(promisedBallot) > 0) {
        votes.clear();
        if (address().equals(sender)) return;
        electionLock++;
        LOG.fine(
            String.format(
                "Server %s has higher ballot %s at time %s, server %s is stepping down until %s"
                    + " with electionLock %s",
                sender,
                p1b.ballot(),
                System.currentTimeMillis(),
                address(),
                (System.currentTimeMillis() + ELECTION_MILLIS),
                electionLock));
        set(new ElectionTimer(), ELECTION_MILLIS);
        set(new HeartBeatCheckTimer(promisedBallot), HEARTBEAT_CHECK_MILLIS);
      }
      return;
    }

    mergeLogs(p1b.log());
    slotIn = lastNonEmpty() + 1;

    int previousSize = votes.size();
    votes.put(sender, p1b);
    int size = votes.size();
    if (previousSize <= servers.length / 2 && size > servers.length / 2) {
      LOG.fine(
          String.format(
              "Server %s has become leader at time %s with ballot %s",
              address(), System.currentTimeMillis(), promisedBallot));
      broadcastMessage(new HeartBeat(promisedBallot, slotOut, log), servers);

      Address[] remainingServers =
          Arrays.stream(servers)
              .filter(address -> !votes.containsKey(address))
              .toArray(Address[]::new);

      for (int i = slotOut; i < slotIn; i++) {
        if (!log.containsKey(i)) {
          Accept accept = new Accept(promisedBallot, i, null, log);
          broadcastMessage(accept, remainingServers);
          set(new AcceptTimer(accept), ACCEPT_MILLIS);
        } else if (log.get(i).status() == PaxosLogSlotStatus.ACCEPTED) {
          Accept accept = new Accept(promisedBallot, i, log.get(i).command(), log);
          LOG.fine(
              String.format(
                  "Server %s is leader at time %s, proposing command %s at slot %s with ballot %s",
                  address(), System.currentTimeMillis(), accept.command(), slotIn, promisedBallot));
          broadcastMessage(accept, remainingServers);
          set(new AcceptTimer(accept), ACCEPT_MILLIS);
        } else {
          // CHOSEN...do nothing
        }
      }
      set(new HeartBeatTimer(), HEARTBEAT_MILLIS);
    }
  }

  private void sendLocal(PrepareResponse p1b) {
    handleP1bHelper(p1b, address());
  }

  private void handleP2aHelper(Accept p2a, Address sender) {
    if (p2a.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

    LOG.fine(
        String.format(
            "Server %s received accept message %s, %s, %s from %s at time %s",
            address(),
            p2a.ballot(),
            p2a.slot(),
            p2a.command(),
            sender,
            System.currentTimeMillis()));

    if (p2a.ballot().compareTo(promisedBallot) > 0) {
      promisedBallot = p2a.ballot();
    }

    if (sender.equals(leader())) heartBeats.add(sender);

    LogEntry logEntry = log.get(p2a.slot());
    if (null == logEntry || logEntry.status() == PaxosLogSlotStatus.EMPTY) {
      logEntry = new LogEntry(p2a.ballot(), PaxosLogSlotStatus.ACCEPTED, p2a.command());
      log.put(p2a.slot(), logEntry);
      slotIn = lastNonEmpty() + 1;
    } else if (logEntry.status() == PaxosLogSlotStatus.ACCEPTED
        && p2a.ballot().compareTo(logEntry.ballot()) > 0) {
      logEntry = new LogEntry(p2a.ballot(), PaxosLogSlotStatus.ACCEPTED, p2a.command());
      log.put(p2a.slot(), logEntry);
      slotIn = lastNonEmpty() + 1;
    } else if (logEntry.status() == PaxosLogSlotStatus.CHOSEN) {
      return;
    }

    sendWrapper(new AcceptResponse(p2a.ballot(), p2a.slot(), p2a.command(), p2a.log()), sender);
    mergeLogs(p2a.log());
    slotIn = lastNonEmpty() + 1;
  }

  private void sendLocal(Accept p2a) {
    handleP2aHelper(p2a, address());
  }

  private void handleP2bHelper(AcceptResponse p2b, Address sender) {
    if (p2b.ballot().compareTo(promisedBallot) < 0) {
      return;
    }

    LOG.fine(
        String.format(
            "Server %s received accept response message %s, %s, %s from %s at time %s: Responses:"
                + " %s",
            address(),
            p2b.ballot(),
            p2b.slot(),
            p2b.command(),
            sender,
            System.currentTimeMillis(),
            acceptResponses.get(p2b.slot())));

    mergeLogs(p2b.log());
    slotIn = lastNonEmpty() + 1;

    int previousSize = acceptResponses.get(p2b.slot()).size();
    acceptResponses.put(p2b.slot(), sender);
    int size = acceptResponses.get(p2b.slot()).size();

    if (previousSize <= servers.length / 2 && size > servers.length / 2) {
      if (p2b.command() != null && commandTimestamp.containsKey(p2b.command())) {
        LOG.fine(
            String.format(
                "Server %s has majority with servers %s with time diff %s with ballot %s, executing"
                    + " command %s at slot %s",
                address(),
                acceptResponses.get(p2b.slot()),
                System.currentTimeMillis() - commandTimestamp.get(p2b.command()),
                p2b.ballot(),
                p2b.command(),
                p2b.slot()));
      }
      log.put(p2b.slot(), new LogEntry(p2b.ballot(), PaxosLogSlotStatus.CHOSEN, p2b.command()));

      for (int i = 0;
          (i + slotOut < slotIn
              && null != log.get(slotOut + i)
              && log.get(slotOut + i).status() == PaxosLogSlotStatus.CHOSEN);
          i++) {
        AMOCommand command = (AMOCommand) log.get(slotOut + i).command();
        if (null == command) return;
        Result result = app.execute(command);
        send(new PaxosReply((AMOResult) result), command.address());
        commandSet.put(command, true);
        // slotOut++;
      }
    }
  }

  private void sendLocal(AcceptResponse p2b) {
    handleP2bHelper(p2b, address());
  }

  @Data
  public static class Ballot implements Comparable<Ballot>, Serializable {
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
  public static class LogEntry implements Serializable {
    private final Ballot ballot;
    private final PaxosLogSlotStatus status;
    private final Command command;
  }
}
