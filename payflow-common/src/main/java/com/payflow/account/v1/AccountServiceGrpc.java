package com.payflow.account.v1;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.65.1)",
    comments = "Source: account/v1/account.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class AccountServiceGrpc {

  private AccountServiceGrpc() {}

  public static final java.lang.String SERVICE_NAME = "payflow.account.v1.AccountService";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.CreateAccountRequest,
      com.payflow.account.v1.AccountResponse> getCreateAccountMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "CreateAccount",
      requestType = com.payflow.account.v1.CreateAccountRequest.class,
      responseType = com.payflow.account.v1.AccountResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.CreateAccountRequest,
      com.payflow.account.v1.AccountResponse> getCreateAccountMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.CreateAccountRequest, com.payflow.account.v1.AccountResponse> getCreateAccountMethod;
    if ((getCreateAccountMethod = AccountServiceGrpc.getCreateAccountMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getCreateAccountMethod = AccountServiceGrpc.getCreateAccountMethod) == null) {
          AccountServiceGrpc.getCreateAccountMethod = getCreateAccountMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.CreateAccountRequest, com.payflow.account.v1.AccountResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "CreateAccount"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.CreateAccountRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.AccountResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("CreateAccount"))
              .build();
        }
      }
    }
    return getCreateAccountMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.GetAccountRequest,
      com.payflow.account.v1.AccountResponse> getGetAccountMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetAccount",
      requestType = com.payflow.account.v1.GetAccountRequest.class,
      responseType = com.payflow.account.v1.AccountResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.GetAccountRequest,
      com.payflow.account.v1.AccountResponse> getGetAccountMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.GetAccountRequest, com.payflow.account.v1.AccountResponse> getGetAccountMethod;
    if ((getGetAccountMethod = AccountServiceGrpc.getGetAccountMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getGetAccountMethod = AccountServiceGrpc.getGetAccountMethod) == null) {
          AccountServiceGrpc.getGetAccountMethod = getGetAccountMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.GetAccountRequest, com.payflow.account.v1.AccountResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetAccount"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.GetAccountRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.AccountResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("GetAccount"))
              .build();
        }
      }
    }
    return getGetAccountMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.HoldFundsRequest,
      com.payflow.account.v1.HoldFundsResponse> getHoldFundsMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "HoldFunds",
      requestType = com.payflow.account.v1.HoldFundsRequest.class,
      responseType = com.payflow.account.v1.HoldFundsResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.HoldFundsRequest,
      com.payflow.account.v1.HoldFundsResponse> getHoldFundsMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.HoldFundsRequest, com.payflow.account.v1.HoldFundsResponse> getHoldFundsMethod;
    if ((getHoldFundsMethod = AccountServiceGrpc.getHoldFundsMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getHoldFundsMethod = AccountServiceGrpc.getHoldFundsMethod) == null) {
          AccountServiceGrpc.getHoldFundsMethod = getHoldFundsMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.HoldFundsRequest, com.payflow.account.v1.HoldFundsResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "HoldFunds"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.HoldFundsRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.HoldFundsResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("HoldFunds"))
              .build();
        }
      }
    }
    return getHoldFundsMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.ReleaseFundsRequest,
      com.payflow.account.v1.ReleaseFundsResponse> getReleaseFundsMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "ReleaseFunds",
      requestType = com.payflow.account.v1.ReleaseFundsRequest.class,
      responseType = com.payflow.account.v1.ReleaseFundsResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.ReleaseFundsRequest,
      com.payflow.account.v1.ReleaseFundsResponse> getReleaseFundsMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.ReleaseFundsRequest, com.payflow.account.v1.ReleaseFundsResponse> getReleaseFundsMethod;
    if ((getReleaseFundsMethod = AccountServiceGrpc.getReleaseFundsMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getReleaseFundsMethod = AccountServiceGrpc.getReleaseFundsMethod) == null) {
          AccountServiceGrpc.getReleaseFundsMethod = getReleaseFundsMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.ReleaseFundsRequest, com.payflow.account.v1.ReleaseFundsResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "ReleaseFunds"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReleaseFundsRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReleaseFundsResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("ReleaseFunds"))
              .build();
        }
      }
    }
    return getReleaseFundsMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.DebitAccountRequest,
      com.payflow.account.v1.DebitAccountResponse> getDebitAccountMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "DebitAccount",
      requestType = com.payflow.account.v1.DebitAccountRequest.class,
      responseType = com.payflow.account.v1.DebitAccountResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.DebitAccountRequest,
      com.payflow.account.v1.DebitAccountResponse> getDebitAccountMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.DebitAccountRequest, com.payflow.account.v1.DebitAccountResponse> getDebitAccountMethod;
    if ((getDebitAccountMethod = AccountServiceGrpc.getDebitAccountMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getDebitAccountMethod = AccountServiceGrpc.getDebitAccountMethod) == null) {
          AccountServiceGrpc.getDebitAccountMethod = getDebitAccountMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.DebitAccountRequest, com.payflow.account.v1.DebitAccountResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "DebitAccount"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.DebitAccountRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.DebitAccountResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("DebitAccount"))
              .build();
        }
      }
    }
    return getDebitAccountMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseDebitRequest,
      com.payflow.account.v1.ReverseDebitResponse> getReverseDebitMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "ReverseDebit",
      requestType = com.payflow.account.v1.ReverseDebitRequest.class,
      responseType = com.payflow.account.v1.ReverseDebitResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseDebitRequest,
      com.payflow.account.v1.ReverseDebitResponse> getReverseDebitMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseDebitRequest, com.payflow.account.v1.ReverseDebitResponse> getReverseDebitMethod;
    if ((getReverseDebitMethod = AccountServiceGrpc.getReverseDebitMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getReverseDebitMethod = AccountServiceGrpc.getReverseDebitMethod) == null) {
          AccountServiceGrpc.getReverseDebitMethod = getReverseDebitMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.ReverseDebitRequest, com.payflow.account.v1.ReverseDebitResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "ReverseDebit"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReverseDebitRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReverseDebitResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("ReverseDebit"))
              .build();
        }
      }
    }
    return getReverseDebitMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.CreditAccountRequest,
      com.payflow.account.v1.CreditAccountResponse> getCreditAccountMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "CreditAccount",
      requestType = com.payflow.account.v1.CreditAccountRequest.class,
      responseType = com.payflow.account.v1.CreditAccountResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.CreditAccountRequest,
      com.payflow.account.v1.CreditAccountResponse> getCreditAccountMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.CreditAccountRequest, com.payflow.account.v1.CreditAccountResponse> getCreditAccountMethod;
    if ((getCreditAccountMethod = AccountServiceGrpc.getCreditAccountMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getCreditAccountMethod = AccountServiceGrpc.getCreditAccountMethod) == null) {
          AccountServiceGrpc.getCreditAccountMethod = getCreditAccountMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.CreditAccountRequest, com.payflow.account.v1.CreditAccountResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "CreditAccount"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.CreditAccountRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.CreditAccountResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("CreditAccount"))
              .build();
        }
      }
    }
    return getCreditAccountMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseCreditRequest,
      com.payflow.account.v1.ReverseCreditResponse> getReverseCreditMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "ReverseCredit",
      requestType = com.payflow.account.v1.ReverseCreditRequest.class,
      responseType = com.payflow.account.v1.ReverseCreditResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseCreditRequest,
      com.payflow.account.v1.ReverseCreditResponse> getReverseCreditMethod() {
    io.grpc.MethodDescriptor<com.payflow.account.v1.ReverseCreditRequest, com.payflow.account.v1.ReverseCreditResponse> getReverseCreditMethod;
    if ((getReverseCreditMethod = AccountServiceGrpc.getReverseCreditMethod) == null) {
      synchronized (AccountServiceGrpc.class) {
        if ((getReverseCreditMethod = AccountServiceGrpc.getReverseCreditMethod) == null) {
          AccountServiceGrpc.getReverseCreditMethod = getReverseCreditMethod =
              io.grpc.MethodDescriptor.<com.payflow.account.v1.ReverseCreditRequest, com.payflow.account.v1.ReverseCreditResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "ReverseCredit"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReverseCreditRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.account.v1.ReverseCreditResponse.getDefaultInstance()))
              .setSchemaDescriptor(new AccountServiceMethodDescriptorSupplier("ReverseCredit"))
              .build();
        }
      }
    }
    return getReverseCreditMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static AccountServiceStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<AccountServiceStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<AccountServiceStub>() {
        @java.lang.Override
        public AccountServiceStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new AccountServiceStub(channel, callOptions);
        }
      };
    return AccountServiceStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static AccountServiceBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<AccountServiceBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<AccountServiceBlockingStub>() {
        @java.lang.Override
        public AccountServiceBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new AccountServiceBlockingStub(channel, callOptions);
        }
      };
    return AccountServiceBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static AccountServiceFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<AccountServiceFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<AccountServiceFutureStub>() {
        @java.lang.Override
        public AccountServiceFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new AccountServiceFutureStub(channel, callOptions);
        }
      };
    return AccountServiceFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void createAccount(com.payflow.account.v1.CreateAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getCreateAccountMethod(), responseObserver);
    }

    /**
     */
    default void getAccount(com.payflow.account.v1.GetAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetAccountMethod(), responseObserver);
    }

    /**
     */
    default void holdFunds(com.payflow.account.v1.HoldFundsRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.HoldFundsResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getHoldFundsMethod(), responseObserver);
    }

    /**
     */
    default void releaseFunds(com.payflow.account.v1.ReleaseFundsRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReleaseFundsResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getReleaseFundsMethod(), responseObserver);
    }

    /**
     */
    default void debitAccount(com.payflow.account.v1.DebitAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.DebitAccountResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getDebitAccountMethod(), responseObserver);
    }

    /**
     */
    default void reverseDebit(com.payflow.account.v1.ReverseDebitRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseDebitResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getReverseDebitMethod(), responseObserver);
    }

    /**
     * <pre>
     * Credits the destination of a payment. Idempotent per payment_id.
     * </pre>
     */
    default void creditAccount(com.payflow.account.v1.CreditAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.CreditAccountResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getCreditAccountMethod(), responseObserver);
    }

    /**
     * <pre>
     * Compensation for CreditAccount. A no-op when the payment was never credited or is already reversed.
     * </pre>
     */
    default void reverseCredit(com.payflow.account.v1.ReverseCreditRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseCreditResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getReverseCreditMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service AccountService.
   */
  public static abstract class AccountServiceImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return AccountServiceGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service AccountService.
   */
  public static final class AccountServiceStub
      extends io.grpc.stub.AbstractAsyncStub<AccountServiceStub> {
    private AccountServiceStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected AccountServiceStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new AccountServiceStub(channel, callOptions);
    }

    /**
     */
    public void createAccount(com.payflow.account.v1.CreateAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getCreateAccountMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void getAccount(com.payflow.account.v1.GetAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetAccountMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void holdFunds(com.payflow.account.v1.HoldFundsRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.HoldFundsResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getHoldFundsMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void releaseFunds(com.payflow.account.v1.ReleaseFundsRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReleaseFundsResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getReleaseFundsMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void debitAccount(com.payflow.account.v1.DebitAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.DebitAccountResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getDebitAccountMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void reverseDebit(com.payflow.account.v1.ReverseDebitRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseDebitResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getReverseDebitMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     * <pre>
     * Credits the destination of a payment. Idempotent per payment_id.
     * </pre>
     */
    public void creditAccount(com.payflow.account.v1.CreditAccountRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.CreditAccountResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getCreditAccountMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     * <pre>
     * Compensation for CreditAccount. A no-op when the payment was never credited or is already reversed.
     * </pre>
     */
    public void reverseCredit(com.payflow.account.v1.ReverseCreditRequest request,
        io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseCreditResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getReverseCreditMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service AccountService.
   */
  public static final class AccountServiceBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<AccountServiceBlockingStub> {
    private AccountServiceBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected AccountServiceBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new AccountServiceBlockingStub(channel, callOptions);
    }

    /**
     */
    public com.payflow.account.v1.AccountResponse createAccount(com.payflow.account.v1.CreateAccountRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getCreateAccountMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.account.v1.AccountResponse getAccount(com.payflow.account.v1.GetAccountRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetAccountMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.account.v1.HoldFundsResponse holdFunds(com.payflow.account.v1.HoldFundsRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getHoldFundsMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.account.v1.ReleaseFundsResponse releaseFunds(com.payflow.account.v1.ReleaseFundsRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getReleaseFundsMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.account.v1.DebitAccountResponse debitAccount(com.payflow.account.v1.DebitAccountRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getDebitAccountMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.account.v1.ReverseDebitResponse reverseDebit(com.payflow.account.v1.ReverseDebitRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getReverseDebitMethod(), getCallOptions(), request);
    }

    /**
     * <pre>
     * Credits the destination of a payment. Idempotent per payment_id.
     * </pre>
     */
    public com.payflow.account.v1.CreditAccountResponse creditAccount(com.payflow.account.v1.CreditAccountRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getCreditAccountMethod(), getCallOptions(), request);
    }

    /**
     * <pre>
     * Compensation for CreditAccount. A no-op when the payment was never credited or is already reversed.
     * </pre>
     */
    public com.payflow.account.v1.ReverseCreditResponse reverseCredit(com.payflow.account.v1.ReverseCreditRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getReverseCreditMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service AccountService.
   */
  public static final class AccountServiceFutureStub
      extends io.grpc.stub.AbstractFutureStub<AccountServiceFutureStub> {
    private AccountServiceFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected AccountServiceFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new AccountServiceFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.AccountResponse> createAccount(
        com.payflow.account.v1.CreateAccountRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getCreateAccountMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.AccountResponse> getAccount(
        com.payflow.account.v1.GetAccountRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetAccountMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.HoldFundsResponse> holdFunds(
        com.payflow.account.v1.HoldFundsRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getHoldFundsMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.ReleaseFundsResponse> releaseFunds(
        com.payflow.account.v1.ReleaseFundsRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getReleaseFundsMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.DebitAccountResponse> debitAccount(
        com.payflow.account.v1.DebitAccountRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getDebitAccountMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.ReverseDebitResponse> reverseDebit(
        com.payflow.account.v1.ReverseDebitRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getReverseDebitMethod(), getCallOptions()), request);
    }

    /**
     * <pre>
     * Credits the destination of a payment. Idempotent per payment_id.
     * </pre>
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.CreditAccountResponse> creditAccount(
        com.payflow.account.v1.CreditAccountRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getCreditAccountMethod(), getCallOptions()), request);
    }

    /**
     * <pre>
     * Compensation for CreditAccount. A no-op when the payment was never credited or is already reversed.
     * </pre>
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.account.v1.ReverseCreditResponse> reverseCredit(
        com.payflow.account.v1.ReverseCreditRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getReverseCreditMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_CREATE_ACCOUNT = 0;
  private static final int METHODID_GET_ACCOUNT = 1;
  private static final int METHODID_HOLD_FUNDS = 2;
  private static final int METHODID_RELEASE_FUNDS = 3;
  private static final int METHODID_DEBIT_ACCOUNT = 4;
  private static final int METHODID_REVERSE_DEBIT = 5;
  private static final int METHODID_CREDIT_ACCOUNT = 6;
  private static final int METHODID_REVERSE_CREDIT = 7;

  private static final class MethodHandlers<Req, Resp> implements
      io.grpc.stub.ServerCalls.UnaryMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ServerStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.ClientStreamingMethod<Req, Resp>,
      io.grpc.stub.ServerCalls.BidiStreamingMethod<Req, Resp> {
    private final AsyncService serviceImpl;
    private final int methodId;

    MethodHandlers(AsyncService serviceImpl, int methodId) {
      this.serviceImpl = serviceImpl;
      this.methodId = methodId;
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public void invoke(Req request, io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        case METHODID_CREATE_ACCOUNT:
          serviceImpl.createAccount((com.payflow.account.v1.CreateAccountRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse>) responseObserver);
          break;
        case METHODID_GET_ACCOUNT:
          serviceImpl.getAccount((com.payflow.account.v1.GetAccountRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.AccountResponse>) responseObserver);
          break;
        case METHODID_HOLD_FUNDS:
          serviceImpl.holdFunds((com.payflow.account.v1.HoldFundsRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.HoldFundsResponse>) responseObserver);
          break;
        case METHODID_RELEASE_FUNDS:
          serviceImpl.releaseFunds((com.payflow.account.v1.ReleaseFundsRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.ReleaseFundsResponse>) responseObserver);
          break;
        case METHODID_DEBIT_ACCOUNT:
          serviceImpl.debitAccount((com.payflow.account.v1.DebitAccountRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.DebitAccountResponse>) responseObserver);
          break;
        case METHODID_REVERSE_DEBIT:
          serviceImpl.reverseDebit((com.payflow.account.v1.ReverseDebitRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseDebitResponse>) responseObserver);
          break;
        case METHODID_CREDIT_ACCOUNT:
          serviceImpl.creditAccount((com.payflow.account.v1.CreditAccountRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.CreditAccountResponse>) responseObserver);
          break;
        case METHODID_REVERSE_CREDIT:
          serviceImpl.reverseCredit((com.payflow.account.v1.ReverseCreditRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.account.v1.ReverseCreditResponse>) responseObserver);
          break;
        default:
          throw new AssertionError();
      }
    }

    @java.lang.Override
    @java.lang.SuppressWarnings("unchecked")
    public io.grpc.stub.StreamObserver<Req> invoke(
        io.grpc.stub.StreamObserver<Resp> responseObserver) {
      switch (methodId) {
        default:
          throw new AssertionError();
      }
    }
  }

  public static final io.grpc.ServerServiceDefinition bindService(AsyncService service) {
    return io.grpc.ServerServiceDefinition.builder(getServiceDescriptor())
        .addMethod(
          getCreateAccountMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.CreateAccountRequest,
              com.payflow.account.v1.AccountResponse>(
                service, METHODID_CREATE_ACCOUNT)))
        .addMethod(
          getGetAccountMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.GetAccountRequest,
              com.payflow.account.v1.AccountResponse>(
                service, METHODID_GET_ACCOUNT)))
        .addMethod(
          getHoldFundsMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.HoldFundsRequest,
              com.payflow.account.v1.HoldFundsResponse>(
                service, METHODID_HOLD_FUNDS)))
        .addMethod(
          getReleaseFundsMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.ReleaseFundsRequest,
              com.payflow.account.v1.ReleaseFundsResponse>(
                service, METHODID_RELEASE_FUNDS)))
        .addMethod(
          getDebitAccountMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.DebitAccountRequest,
              com.payflow.account.v1.DebitAccountResponse>(
                service, METHODID_DEBIT_ACCOUNT)))
        .addMethod(
          getReverseDebitMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.ReverseDebitRequest,
              com.payflow.account.v1.ReverseDebitResponse>(
                service, METHODID_REVERSE_DEBIT)))
        .addMethod(
          getCreditAccountMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.CreditAccountRequest,
              com.payflow.account.v1.CreditAccountResponse>(
                service, METHODID_CREDIT_ACCOUNT)))
        .addMethod(
          getReverseCreditMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.account.v1.ReverseCreditRequest,
              com.payflow.account.v1.ReverseCreditResponse>(
                service, METHODID_REVERSE_CREDIT)))
        .build();
  }

  private static abstract class AccountServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    AccountServiceBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return com.payflow.account.v1.AccountProto.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("AccountService");
    }
  }

  private static final class AccountServiceFileDescriptorSupplier
      extends AccountServiceBaseDescriptorSupplier {
    AccountServiceFileDescriptorSupplier() {}
  }

  private static final class AccountServiceMethodDescriptorSupplier
      extends AccountServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    AccountServiceMethodDescriptorSupplier(java.lang.String methodName) {
      this.methodName = methodName;
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.MethodDescriptor getMethodDescriptor() {
      return getServiceDescriptor().findMethodByName(methodName);
    }
  }

  private static volatile io.grpc.ServiceDescriptor serviceDescriptor;

  public static io.grpc.ServiceDescriptor getServiceDescriptor() {
    io.grpc.ServiceDescriptor result = serviceDescriptor;
    if (result == null) {
      synchronized (AccountServiceGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new AccountServiceFileDescriptorSupplier())
              .addMethod(getCreateAccountMethod())
              .addMethod(getGetAccountMethod())
              .addMethod(getHoldFundsMethod())
              .addMethod(getReleaseFundsMethod())
              .addMethod(getDebitAccountMethod())
              .addMethod(getReverseDebitMethod())
              .addMethod(getCreditAccountMethod())
              .addMethod(getReverseCreditMethod())
              .build();
        }
      }
    }
    return result;
  }
}
