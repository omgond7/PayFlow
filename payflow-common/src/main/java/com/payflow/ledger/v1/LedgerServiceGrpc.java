package com.payflow.ledger.v1;

import static io.grpc.MethodDescriptor.generateFullMethodName;

/**
 */
@javax.annotation.Generated(
    value = "by gRPC proto compiler (version 1.65.1)",
    comments = "Source: ledger/v1/ledger.proto")
@io.grpc.stub.annotations.GrpcGenerated
public final class LedgerServiceGrpc {

  private LedgerServiceGrpc() {}

  public static final java.lang.String SERVICE_NAME = "payflow.ledger.v1.LedgerService";

  // Static method descriptors that strictly reflect the proto.
  private static volatile io.grpc.MethodDescriptor<com.payflow.ledger.v1.PostTransactionRequest,
      com.payflow.ledger.v1.PostTransactionResponse> getPostTransactionMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "PostTransaction",
      requestType = com.payflow.ledger.v1.PostTransactionRequest.class,
      responseType = com.payflow.ledger.v1.PostTransactionResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.ledger.v1.PostTransactionRequest,
      com.payflow.ledger.v1.PostTransactionResponse> getPostTransactionMethod() {
    io.grpc.MethodDescriptor<com.payflow.ledger.v1.PostTransactionRequest, com.payflow.ledger.v1.PostTransactionResponse> getPostTransactionMethod;
    if ((getPostTransactionMethod = LedgerServiceGrpc.getPostTransactionMethod) == null) {
      synchronized (LedgerServiceGrpc.class) {
        if ((getPostTransactionMethod = LedgerServiceGrpc.getPostTransactionMethod) == null) {
          LedgerServiceGrpc.getPostTransactionMethod = getPostTransactionMethod =
              io.grpc.MethodDescriptor.<com.payflow.ledger.v1.PostTransactionRequest, com.payflow.ledger.v1.PostTransactionResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "PostTransaction"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.PostTransactionRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.PostTransactionResponse.getDefaultInstance()))
              .setSchemaDescriptor(new LedgerServiceMethodDescriptorSupplier("PostTransaction"))
              .build();
        }
      }
    }
    return getPostTransactionMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.ledger.v1.ReverseTransactionRequest,
      com.payflow.ledger.v1.ReverseTransactionResponse> getReverseTransactionMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "ReverseTransaction",
      requestType = com.payflow.ledger.v1.ReverseTransactionRequest.class,
      responseType = com.payflow.ledger.v1.ReverseTransactionResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.ledger.v1.ReverseTransactionRequest,
      com.payflow.ledger.v1.ReverseTransactionResponse> getReverseTransactionMethod() {
    io.grpc.MethodDescriptor<com.payflow.ledger.v1.ReverseTransactionRequest, com.payflow.ledger.v1.ReverseTransactionResponse> getReverseTransactionMethod;
    if ((getReverseTransactionMethod = LedgerServiceGrpc.getReverseTransactionMethod) == null) {
      synchronized (LedgerServiceGrpc.class) {
        if ((getReverseTransactionMethod = LedgerServiceGrpc.getReverseTransactionMethod) == null) {
          LedgerServiceGrpc.getReverseTransactionMethod = getReverseTransactionMethod =
              io.grpc.MethodDescriptor.<com.payflow.ledger.v1.ReverseTransactionRequest, com.payflow.ledger.v1.ReverseTransactionResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "ReverseTransaction"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.ReverseTransactionRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.ReverseTransactionResponse.getDefaultInstance()))
              .setSchemaDescriptor(new LedgerServiceMethodDescriptorSupplier("ReverseTransaction"))
              .build();
        }
      }
    }
    return getReverseTransactionMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetEntriesRequest,
      com.payflow.ledger.v1.GetEntriesResponse> getGetEntriesMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetEntries",
      requestType = com.payflow.ledger.v1.GetEntriesRequest.class,
      responseType = com.payflow.ledger.v1.GetEntriesResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetEntriesRequest,
      com.payflow.ledger.v1.GetEntriesResponse> getGetEntriesMethod() {
    io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetEntriesRequest, com.payflow.ledger.v1.GetEntriesResponse> getGetEntriesMethod;
    if ((getGetEntriesMethod = LedgerServiceGrpc.getGetEntriesMethod) == null) {
      synchronized (LedgerServiceGrpc.class) {
        if ((getGetEntriesMethod = LedgerServiceGrpc.getGetEntriesMethod) == null) {
          LedgerServiceGrpc.getGetEntriesMethod = getGetEntriesMethod =
              io.grpc.MethodDescriptor.<com.payflow.ledger.v1.GetEntriesRequest, com.payflow.ledger.v1.GetEntriesResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetEntries"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.GetEntriesRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.GetEntriesResponse.getDefaultInstance()))
              .setSchemaDescriptor(new LedgerServiceMethodDescriptorSupplier("GetEntries"))
              .build();
        }
      }
    }
    return getGetEntriesMethod;
  }

  private static volatile io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetBalanceAtTimeRequest,
      com.payflow.ledger.v1.GetBalanceAtTimeResponse> getGetBalanceAtTimeMethod;

  @io.grpc.stub.annotations.RpcMethod(
      fullMethodName = SERVICE_NAME + '/' + "GetBalanceAtTime",
      requestType = com.payflow.ledger.v1.GetBalanceAtTimeRequest.class,
      responseType = com.payflow.ledger.v1.GetBalanceAtTimeResponse.class,
      methodType = io.grpc.MethodDescriptor.MethodType.UNARY)
  public static io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetBalanceAtTimeRequest,
      com.payflow.ledger.v1.GetBalanceAtTimeResponse> getGetBalanceAtTimeMethod() {
    io.grpc.MethodDescriptor<com.payflow.ledger.v1.GetBalanceAtTimeRequest, com.payflow.ledger.v1.GetBalanceAtTimeResponse> getGetBalanceAtTimeMethod;
    if ((getGetBalanceAtTimeMethod = LedgerServiceGrpc.getGetBalanceAtTimeMethod) == null) {
      synchronized (LedgerServiceGrpc.class) {
        if ((getGetBalanceAtTimeMethod = LedgerServiceGrpc.getGetBalanceAtTimeMethod) == null) {
          LedgerServiceGrpc.getGetBalanceAtTimeMethod = getGetBalanceAtTimeMethod =
              io.grpc.MethodDescriptor.<com.payflow.ledger.v1.GetBalanceAtTimeRequest, com.payflow.ledger.v1.GetBalanceAtTimeResponse>newBuilder()
              .setType(io.grpc.MethodDescriptor.MethodType.UNARY)
              .setFullMethodName(generateFullMethodName(SERVICE_NAME, "GetBalanceAtTime"))
              .setSampledToLocalTracing(true)
              .setRequestMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.GetBalanceAtTimeRequest.getDefaultInstance()))
              .setResponseMarshaller(io.grpc.protobuf.ProtoUtils.marshaller(
                  com.payflow.ledger.v1.GetBalanceAtTimeResponse.getDefaultInstance()))
              .setSchemaDescriptor(new LedgerServiceMethodDescriptorSupplier("GetBalanceAtTime"))
              .build();
        }
      }
    }
    return getGetBalanceAtTimeMethod;
  }

  /**
   * Creates a new async stub that supports all call types for the service
   */
  public static LedgerServiceStub newStub(io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<LedgerServiceStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<LedgerServiceStub>() {
        @java.lang.Override
        public LedgerServiceStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new LedgerServiceStub(channel, callOptions);
        }
      };
    return LedgerServiceStub.newStub(factory, channel);
  }

  /**
   * Creates a new blocking-style stub that supports unary and streaming output calls on the service
   */
  public static LedgerServiceBlockingStub newBlockingStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<LedgerServiceBlockingStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<LedgerServiceBlockingStub>() {
        @java.lang.Override
        public LedgerServiceBlockingStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new LedgerServiceBlockingStub(channel, callOptions);
        }
      };
    return LedgerServiceBlockingStub.newStub(factory, channel);
  }

  /**
   * Creates a new ListenableFuture-style stub that supports unary calls on the service
   */
  public static LedgerServiceFutureStub newFutureStub(
      io.grpc.Channel channel) {
    io.grpc.stub.AbstractStub.StubFactory<LedgerServiceFutureStub> factory =
      new io.grpc.stub.AbstractStub.StubFactory<LedgerServiceFutureStub>() {
        @java.lang.Override
        public LedgerServiceFutureStub newStub(io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
          return new LedgerServiceFutureStub(channel, callOptions);
        }
      };
    return LedgerServiceFutureStub.newStub(factory, channel);
  }

  /**
   */
  public interface AsyncService {

    /**
     */
    default void postTransaction(com.payflow.ledger.v1.PostTransactionRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.PostTransactionResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getPostTransactionMethod(), responseObserver);
    }

    /**
     */
    default void reverseTransaction(com.payflow.ledger.v1.ReverseTransactionRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.ReverseTransactionResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getReverseTransactionMethod(), responseObserver);
    }

    /**
     */
    default void getEntries(com.payflow.ledger.v1.GetEntriesRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetEntriesResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetEntriesMethod(), responseObserver);
    }

    /**
     */
    default void getBalanceAtTime(com.payflow.ledger.v1.GetBalanceAtTimeRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetBalanceAtTimeResponse> responseObserver) {
      io.grpc.stub.ServerCalls.asyncUnimplementedUnaryCall(getGetBalanceAtTimeMethod(), responseObserver);
    }
  }

  /**
   * Base class for the server implementation of the service LedgerService.
   */
  public static abstract class LedgerServiceImplBase
      implements io.grpc.BindableService, AsyncService {

    @java.lang.Override public final io.grpc.ServerServiceDefinition bindService() {
      return LedgerServiceGrpc.bindService(this);
    }
  }

  /**
   * A stub to allow clients to do asynchronous rpc calls to service LedgerService.
   */
  public static final class LedgerServiceStub
      extends io.grpc.stub.AbstractAsyncStub<LedgerServiceStub> {
    private LedgerServiceStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected LedgerServiceStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new LedgerServiceStub(channel, callOptions);
    }

    /**
     */
    public void postTransaction(com.payflow.ledger.v1.PostTransactionRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.PostTransactionResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getPostTransactionMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void reverseTransaction(com.payflow.ledger.v1.ReverseTransactionRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.ReverseTransactionResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getReverseTransactionMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void getEntries(com.payflow.ledger.v1.GetEntriesRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetEntriesResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetEntriesMethod(), getCallOptions()), request, responseObserver);
    }

    /**
     */
    public void getBalanceAtTime(com.payflow.ledger.v1.GetBalanceAtTimeRequest request,
        io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetBalanceAtTimeResponse> responseObserver) {
      io.grpc.stub.ClientCalls.asyncUnaryCall(
          getChannel().newCall(getGetBalanceAtTimeMethod(), getCallOptions()), request, responseObserver);
    }
  }

  /**
   * A stub to allow clients to do synchronous rpc calls to service LedgerService.
   */
  public static final class LedgerServiceBlockingStub
      extends io.grpc.stub.AbstractBlockingStub<LedgerServiceBlockingStub> {
    private LedgerServiceBlockingStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected LedgerServiceBlockingStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new LedgerServiceBlockingStub(channel, callOptions);
    }

    /**
     */
    public com.payflow.ledger.v1.PostTransactionResponse postTransaction(com.payflow.ledger.v1.PostTransactionRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getPostTransactionMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.ledger.v1.ReverseTransactionResponse reverseTransaction(com.payflow.ledger.v1.ReverseTransactionRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getReverseTransactionMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.ledger.v1.GetEntriesResponse getEntries(com.payflow.ledger.v1.GetEntriesRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetEntriesMethod(), getCallOptions(), request);
    }

    /**
     */
    public com.payflow.ledger.v1.GetBalanceAtTimeResponse getBalanceAtTime(com.payflow.ledger.v1.GetBalanceAtTimeRequest request) {
      return io.grpc.stub.ClientCalls.blockingUnaryCall(
          getChannel(), getGetBalanceAtTimeMethod(), getCallOptions(), request);
    }
  }

  /**
   * A stub to allow clients to do ListenableFuture-style rpc calls to service LedgerService.
   */
  public static final class LedgerServiceFutureStub
      extends io.grpc.stub.AbstractFutureStub<LedgerServiceFutureStub> {
    private LedgerServiceFutureStub(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      super(channel, callOptions);
    }

    @java.lang.Override
    protected LedgerServiceFutureStub build(
        io.grpc.Channel channel, io.grpc.CallOptions callOptions) {
      return new LedgerServiceFutureStub(channel, callOptions);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.ledger.v1.PostTransactionResponse> postTransaction(
        com.payflow.ledger.v1.PostTransactionRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getPostTransactionMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.ledger.v1.ReverseTransactionResponse> reverseTransaction(
        com.payflow.ledger.v1.ReverseTransactionRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getReverseTransactionMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.ledger.v1.GetEntriesResponse> getEntries(
        com.payflow.ledger.v1.GetEntriesRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetEntriesMethod(), getCallOptions()), request);
    }

    /**
     */
    public com.google.common.util.concurrent.ListenableFuture<com.payflow.ledger.v1.GetBalanceAtTimeResponse> getBalanceAtTime(
        com.payflow.ledger.v1.GetBalanceAtTimeRequest request) {
      return io.grpc.stub.ClientCalls.futureUnaryCall(
          getChannel().newCall(getGetBalanceAtTimeMethod(), getCallOptions()), request);
    }
  }

  private static final int METHODID_POST_TRANSACTION = 0;
  private static final int METHODID_REVERSE_TRANSACTION = 1;
  private static final int METHODID_GET_ENTRIES = 2;
  private static final int METHODID_GET_BALANCE_AT_TIME = 3;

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
        case METHODID_POST_TRANSACTION:
          serviceImpl.postTransaction((com.payflow.ledger.v1.PostTransactionRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.ledger.v1.PostTransactionResponse>) responseObserver);
          break;
        case METHODID_REVERSE_TRANSACTION:
          serviceImpl.reverseTransaction((com.payflow.ledger.v1.ReverseTransactionRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.ledger.v1.ReverseTransactionResponse>) responseObserver);
          break;
        case METHODID_GET_ENTRIES:
          serviceImpl.getEntries((com.payflow.ledger.v1.GetEntriesRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetEntriesResponse>) responseObserver);
          break;
        case METHODID_GET_BALANCE_AT_TIME:
          serviceImpl.getBalanceAtTime((com.payflow.ledger.v1.GetBalanceAtTimeRequest) request,
              (io.grpc.stub.StreamObserver<com.payflow.ledger.v1.GetBalanceAtTimeResponse>) responseObserver);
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
          getPostTransactionMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.ledger.v1.PostTransactionRequest,
              com.payflow.ledger.v1.PostTransactionResponse>(
                service, METHODID_POST_TRANSACTION)))
        .addMethod(
          getReverseTransactionMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.ledger.v1.ReverseTransactionRequest,
              com.payflow.ledger.v1.ReverseTransactionResponse>(
                service, METHODID_REVERSE_TRANSACTION)))
        .addMethod(
          getGetEntriesMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.ledger.v1.GetEntriesRequest,
              com.payflow.ledger.v1.GetEntriesResponse>(
                service, METHODID_GET_ENTRIES)))
        .addMethod(
          getGetBalanceAtTimeMethod(),
          io.grpc.stub.ServerCalls.asyncUnaryCall(
            new MethodHandlers<
              com.payflow.ledger.v1.GetBalanceAtTimeRequest,
              com.payflow.ledger.v1.GetBalanceAtTimeResponse>(
                service, METHODID_GET_BALANCE_AT_TIME)))
        .build();
  }

  private static abstract class LedgerServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoFileDescriptorSupplier, io.grpc.protobuf.ProtoServiceDescriptorSupplier {
    LedgerServiceBaseDescriptorSupplier() {}

    @java.lang.Override
    public com.google.protobuf.Descriptors.FileDescriptor getFileDescriptor() {
      return com.payflow.ledger.v1.LedgerProto.getDescriptor();
    }

    @java.lang.Override
    public com.google.protobuf.Descriptors.ServiceDescriptor getServiceDescriptor() {
      return getFileDescriptor().findServiceByName("LedgerService");
    }
  }

  private static final class LedgerServiceFileDescriptorSupplier
      extends LedgerServiceBaseDescriptorSupplier {
    LedgerServiceFileDescriptorSupplier() {}
  }

  private static final class LedgerServiceMethodDescriptorSupplier
      extends LedgerServiceBaseDescriptorSupplier
      implements io.grpc.protobuf.ProtoMethodDescriptorSupplier {
    private final java.lang.String methodName;

    LedgerServiceMethodDescriptorSupplier(java.lang.String methodName) {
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
      synchronized (LedgerServiceGrpc.class) {
        result = serviceDescriptor;
        if (result == null) {
          serviceDescriptor = result = io.grpc.ServiceDescriptor.newBuilder(SERVICE_NAME)
              .setSchemaDescriptor(new LedgerServiceFileDescriptorSupplier())
              .addMethod(getPostTransactionMethod())
              .addMethod(getReverseTransactionMethod())
              .addMethod(getGetEntriesMethod())
              .addMethod(getGetBalanceAtTimeMethod())
              .build();
        }
      }
    }
    return result;
  }
}
