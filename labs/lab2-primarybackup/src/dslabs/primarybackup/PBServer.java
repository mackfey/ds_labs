package dslabs.primarybackup;

import static dslabs.primarybackup.PingTimer.PING_MILLIS;
import static dslabs.primarybackup.StateTransferTimer.STATE_TRANSFER_MILLIS;
import static dslabs.primarybackup.ViewServer.STARTUP_VIEWNUM;

import dslabs.atmostonce.AMOApplication;
import dslabs.atmostonce.AMOCommand;
import dslabs.atmostonce.AMOResult;
import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Command;
import dslabs.framework.Node;
import dslabs.framework.Result;
import lombok.EqualsAndHashCode;
import lombok.ToString;

@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
class PBServer extends Node {
  private final Address viewServer;

  // Your code here...
  private Application app;
  private View view = new View(STARTUP_VIEWNUM, null, null);
  // private Queue<AMOCommand> requests = new LinkedList<>();
  private Command command;
  private boolean stateTransfer = false;
  private boolean stateTransferComplete = false;
  private boolean forwardingRequest = false;

  /* -----------------------------------------------------------------------------------------------
   *  Construction and Initialization
   * ---------------------------------------------------------------------------------------------*/
  PBServer(Address address, Address viewServer, Application app) {
    super(address);
    this.viewServer = viewServer;

    // Your code here...
    this.app = new AMOApplication<>(app);
  }

  @Override
  public void init() {
    // Your code here...
    send(new Ping(view.viewNum()), viewServer);
    set(new PingTimer(), PING_MILLIS);
    send(new GetView(), viewServer);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Message Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void handleRequest(Request m, Address sender) {
    // Your code here...
    if (!address().equals(view.primary()) || busy()) return;

    if (null == view.backup()) {
      Result result = app.execute(m.command());
      send(new Reply((AMOResult) result), sender);
      return;
    }

    forwardingRequest = true;
    command = m.command();

    // if (null != view.backup())
    send(new ForwardedRequest(m.command(), sender), view.backup());
    set(
        new ForwardedRequestTimer(m.command(), sender),
        ForwardedRequestTimer.FORWARDED_REQUEST_MILLIS);

    //    Result result = app.execute(m.command());
    //    send(new Reply((AMOResult) result), sender);
  }

  private void handleViewReply(ViewReply m, Address sender) {
    // Your code here...
    if (null != view && view.viewNum() >= m.view().viewNum()) return;

    if (address().equals(m.view().primary())
        && null != view.backup()
        && !stateTransfer
        && !stateTransferComplete) {
      stateTransfer = true;
      send(new StateTransferRequest(app, m.view()), view.backup());
    }

    view = m.view();
    stateTransferComplete = false;
    send(new Ping(view.viewNum()), viewServer);
  }

  // Your code here...
  private void handleForwardedRequest(ForwardedRequest m, Address sender) {
    if (!address().equals(view.backup()) || !sender.equals(view.primary()) || stateTransfer) return;

    Result result = app.execute(m.command());
    send(new ForwardedReply((AMOResult) result, m.sender()), view.primary());
  }

  private void handleForwardedReply(ForwardedReply m, Address sender) {
    if (!address().equals(view.primary()) || !sender.equals(view.backup()) || stateTransfer) return;

    Result result = app.execute(command);
    if (!result.equals(m.result())) return;
    // requests.poll();
    send(new Reply((AMOResult) result), m.sender());
    forwardingRequest = false;
  }

  private void handleGetStateTransfer(GetStateTransfer m, Address sender) {
    if (!address().equals(view.primary()) || null == view.backup() || stateTransfer) return;

    stateTransfer = true;

    send(new StateTransferRequest(app, view), view.backup());
    // set(new StateTransferTimer(), STATE_TRANSFER_MILLIS);
  }

  private void handleStateTransferRequest(StateTransferRequest m, Address sender) {
    if (!address().equals(view.backup())
        || !sender.equals(view.primary())
        || null == view.backup()
        || m.view().viewNum() < view.viewNum()
        || stateTransfer) return;

    stateTransfer = true;

    this.app = m.app(); // new AMOApplication<>(m.app());
    send(new StateTransferReply(view), sender);

    stateTransfer = false;
  }

  private synchronized void handleStateTransferReply(StateTransferReply m, Address sender) {
    if (!address().equals(view.primary())
        || !sender.equals(view.backup())
        || view.viewNum() != m.view().viewNum()) return;

    stateTransfer = false;
    stateTransferComplete = true;
  }

  /* -----------------------------------------------------------------------------------------------
   *  Timer Handlers
   * ---------------------------------------------------------------------------------------------*/
  private void onPingTimer(PingTimer t) {
    // Your code here...
    set(t, PING_MILLIS);
    send(new Ping(view.viewNum()), viewServer);
  }

  // Your code here...
  private void onForwardedRequestTimer(ForwardedRequestTimer t) {
    // if (!requests.contains(t.command())) return;

    if (null != view.backup())
      send(new ForwardedRequest((AMOCommand) t.command(), t.sender()), view.backup());
    set(
        new ForwardedRequestTimer(t.command(), t.sender()),
        ForwardedRequestTimer.FORWARDED_REQUEST_MILLIS);
  }

  private void onStateTransferTimer(StateTransferTimer t) {
    if (!address().equals(view.primary()) || null == view.backup()) return;

    send(new StateTransferRequest(app, view), view.backup());
    set(t, STATE_TRANSFER_MILLIS);
  }

  /* -----------------------------------------------------------------------------------------------
   *  Utils
   * ---------------------------------------------------------------------------------------------*/
  // Your code here...
  private boolean busy() {
    return stateTransfer || forwardingRequest;
  }
}
