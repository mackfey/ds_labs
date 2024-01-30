package dslabs.primarybackup;

import dslabs.atmostonce.AMOApplication;
import dslabs.atmostonce.AMOCommand;
import dslabs.atmostonce.AMOResult;
import dslabs.framework.Address;
import dslabs.framework.Application;
import dslabs.framework.Message;
import lombok.Data;

/* -----------------------------------------------------------------------------------------------
 *  ViewServer Messages
 * ---------------------------------------------------------------------------------------------*/
@Data
class Ping implements Message {
  private final int viewNum;
}

@Data
class GetView implements Message {}

@Data
class ViewReply implements Message {
  private final View view;
}

/* -----------------------------------------------------------------------------------------------
 *  Primary-Backup Messages
 * ---------------------------------------------------------------------------------------------*/
@Data
class Request implements Message {
  // Your code here...
  private final AMOCommand command;
}

@Data
class Reply implements Message {
  // Your code here...
  private final AMOResult result;
}

// Your code here...
@Data
class ForwardedRequest implements Message {
  private final AMOCommand command;
  private final Address sender;
}

@Data
class ForwardedReply implements Message {
  private final AMOResult result;
  private final Address sender;
}

@Data
class GetStateTransfer implements Message {}

@Data
class StateTransferRequest implements Message {
  private final Application app;
  private final View view;
}

@Data
class StateTransferReply implements Message {}