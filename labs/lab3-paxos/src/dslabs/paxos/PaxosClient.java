package dslabs.paxos;

import static dslabs.paxos.ClientTimer.CLIENT_RETRY_MILLIS;

import com.google.common.base.Objects;
import dslabs.atmostonce.AMOCommand;
import dslabs.framework.Address;
import dslabs.framework.Client;
import dslabs.framework.Command;
import dslabs.framework.Node;
import dslabs.framework.Result;
import dslabs.kvstore.KVStore.KVStoreCommand;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.TimeZone;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.extern.java.Log;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
@Log
public final class PaxosClient extends Node implements Client {
  private final Address[] servers;

  // Your code here...
  private PaxosRequest request;
  private Result result;
  private int sequenceNumber = 0;
  private long send;

  private void clientBroadcast(PaxosRequest m) {
    for (Address server : servers) {
      send(m, server);
    }
  }

  /* -----------------------------------------------------------------------------------------------
   *  Construction and Initialization
   * ---------------------------------------------------------------------------------------------*/
  public PaxosClient(Address address, Address[] servers) {
    super(address);
    this.servers = servers;
  }

  @Override
  public synchronized void init() {
    // No need to initialize
  }

  /* -----------------------------------------------------------------------------------------------
   *  Client Methods
   * ---------------------------------------------------------------------------------------------*/
  @Override
  public synchronized void sendCommand(Command operation) {
    // Your code here...
    if (!(operation instanceof KVStoreCommand)) {
      throw new IllegalArgumentException();
    }

    AMOCommand c = new AMOCommand(address(), operation, this.sequenceNumber);

    this.request = new PaxosRequest(c);
    this.result = null;

    clientBroadcast(new PaxosRequest(c));
    send = System.currentTimeMillis();
    LOG.fine(
        String.format(
            "Client %s sent request %s at time %s",
            address(),
            request,
            ZonedDateTime.ofInstant(Instant.ofEpochMilli(send), TimeZone.getDefault().toZoneId())));
    set(new ClientTimer(request), CLIENT_RETRY_MILLIS);
  }

  @Override
  public synchronized boolean hasResult() {
    // Your code here...
    return null != result;
  }

  @Override
  public synchronized Result getResult() throws InterruptedException {
    // Your code here...
    while (null == result) {
      wait();
    }

    return result;
  }

  /* -----------------------------------------------------------------------------------------------
   * Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private synchronized void handlePaxosReply(PaxosReply m, Address sender) {
    // Your code here...
    if (sequenceNumber == m.result().sequenceNum()) {
      long receive = System.currentTimeMillis();
      long latency = receive - send;
      LOG.fine(
          String.format("Client %s received result %s in %d ms", address(), m.result(), latency));
      result = m.result().result();
      ++sequenceNumber;
      notify();
    }
  }

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  private synchronized void onClientTimer(ClientTimer t) {
    // Your code here...
    if (Objects.equal(request, t.request()) && null == result) {
      clientBroadcast(t.request());
      set(t, CLIENT_RETRY_MILLIS);
    }
  }
}
