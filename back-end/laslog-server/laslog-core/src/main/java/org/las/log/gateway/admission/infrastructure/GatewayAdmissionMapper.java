package org.las.log.gateway.admission.infrastructure;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface GatewayAdmissionMapper {
    record Operation(UUID gateway,UUID transfer,UUID connection,long sequence,UUID target,UUID decision){ }
    record Receipt(UUID gateway,UUID transfer,UUID connection,long sequence,UUID target,UUID decision,String outcome,String reason,String revision,Instant issuedAt,Instant expiresAt,long executionVersion){ }
    Operation operation(@Param("gateway") UUID gateway,@Param("transfer") UUID transfer);
    Receipt receipt(@Param("gateway") UUID gateway,@Param("transfer") UUID transfer);
    long latest(@Param("connection") UUID connection);
    int count(@Param("connection") UUID connection);
    int insertOperation(Operation operation);
    int insertReceipt(Receipt receipt);
    long authorityRevision();
    boolean visitorQualified(@Param("principal") UUID principal,@Param("server") UUID server,@Param("time") Instant time);
    boolean futureQualification(@Param("principal") UUID principal,@Param("server") UUID server,@Param("time") Instant time);
}
