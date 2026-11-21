package org.las.log.gateway.source;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface NetworkSourceMapper {
    record Row(UUID attempt,UUID gateway,UUID handle,Instant ageAnchor,String provenance,String authority,String masked,String keyId,byte[] nonce,byte[] ciphertext,String fingerprint) {
        @Override public String toString(){return "NetworkSourceRow[REDACTED]";}
    }
    record Connection(UUID attempt,UUID principal) { }
    @Select("SELECT attempt_id AS attempt,principal_id AS principal FROM laslog.gateway_game_connections WHERE connection_id=#{id}") Connection connection(@Param("id")UUID id);
    @Select("SELECT EXISTS(SELECT 1 FROM laslog.gateway_admission_decisions WHERE connection_id=#{connection} AND server_id=#{server} AND decision='ALLOW')") boolean allowed(@Param("connection")UUID connection,@Param("server")UUID server);
    @Select("SELECT attempt_id AS attempt,gateway_id AS gateway,native_handle AS handle,age_anchor AS ageAnchor,provenance,authority_id AS authority,masked_source AS masked,key_id AS keyId,nonce,ciphertext,fingerprint FROM laslog.minecraft_network_sources WHERE attempt_id=#{attempt} FOR SHARE") Row get(@Param("attempt")UUID attempt);
    @Insert("INSERT INTO laslog.minecraft_network_sources(attempt_id,gateway_id,native_handle,age_anchor,provenance,authority_id,masked_source,key_id,nonce,ciphertext,fingerprint) VALUES(#{attempt},#{gateway},#{handle},#{ageAnchor},#{provenance},#{authority},#{masked},#{keyId},#{nonce},#{ciphertext},#{fingerprint})") int insert(Row row);
}
