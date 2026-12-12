package org.las.log.gateway.execution;

import jakarta.servlet.http.HttpServletRequest;
import org.las.log.api.ApiResponse;
import org.springframework.http.*;

public final class GameExecutionResponse {
    private GameExecutionResponse(){ }
    public static ResponseEntity<?> of(HttpServletRequest request,GameExecutionStatus.Outcome<?> result){return ResponseEntity.status(result.execution().state().equals("ENFORCEMENT_PENDING")?202:200).cacheControl(CacheControl.noStore()).header("X-Game-Execution",result.execution().state()).body(ApiResponse.of(request,result.data()));}
}
