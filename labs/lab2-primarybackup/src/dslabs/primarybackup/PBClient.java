package dslabs.primarybackup;

import static dslabs.primarybackup.ClientTimer.CLIENT_RETRY_MILLIS;
import static dslabs.primarybackup.ViewServer.STARTUP_VIEWNUM;

import com.google.common.base.Objects;
import dslabs.atmostonce.AMOCommand;
import dslabs.framework.Address;
import dslabs.framework.Client;
import dslabs.framework.Command;
import dslabs.framework.Node;
import dslabs.framework.Result;
import dslabs.kvstore.KVStore.KVStoreCommand;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
class PBClient extends Node implements Client {
  private final Address viewServer;

  // Your code here...
  private Command command;
  private Result result;
  private int sequenceNumber = 0;
  private View view = new View(STARTUP_VIEWNUM, null, null);

  /* -----------------------------------------------------------------------------------------------
   *  Construction and Initialization
   * ---------------------------------------------------------------------------------------------*/
  public PBClient(Address address, Address viewServer) {
    super(address);
    this.viewServer = viewServer;
  }

  @Override
  public synchronized void init() {
    // Your code here...
    send(new GetView(), viewServer);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Client Methods
   * ---------------------------------------------------------------------------------------------*/
  @Override
  public synchronized void sendCommand(Command command) {
    // Your code here...
    if (!(command instanceof KVStoreCommand)) {
      throw new IllegalArgumentException();
    }

    AMOCommand c = new AMOCommand(address(), command, this.sequenceNumber);

    this.command = c;
    this.result = null;

    if (null != view.primary()) send(new Request(c), view.primary());
    set(new ClientTimer(c), CLIENT_RETRY_MILLIS);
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
   *  Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private synchronized void handleReply(Reply m, Address sender) {
    // Your code here...
    if (sequenceNumber == m.result().sequenceNum()) {
      result = m.result().result();
      ++sequenceNumber;
      notify();
    }
  }

  private synchronized void handleViewReply(ViewReply m, Address sender) {
    // Your code here...
    view = m.view();
  }

  // Your code here...

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  private synchronized void onClientTimer(ClientTimer t) {
    // Your code here...
    if (Objects.equal(command, t.command()) && null == result) {
      if (null != view.primary()) send(new Request((AMOCommand) command), view.primary());
      send(new GetView(), viewServer);
      set(t, CLIENT_RETRY_MILLIS);
    }
  }
}
