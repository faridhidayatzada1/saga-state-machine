package com.saga.state.rest;

import com.saga.state.errors.BankUnavailableException;
import com.saga.state.service.TransferDto;
import com.saga.state.service.TransferService;
import com.saga.state.service.TransferStatus;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransferControllerTest {

    private static final String REQUEST = "{\"amount\":5,\"sourceIban\":\"1234\",\"destinationIban\":\"1235\"}";

    private final TransferService service = mock(TransferService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new TransferController(service)).build();

    @Test
    void finishedTransferIsAnsweredWith200() throws Exception {
        when(service.transfer(any(), any())).thenReturn(transfer(TransferStatus.COMPLETED));

        mvc.perform(put("/v1/transfer/k1").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void silentBankIsAnsweredWith202AndTheStoredStatus() throws Exception {
        when(service.transfer(any(), any())).thenThrow(new BankUnavailableException("down"));
        when(service.find("k1")).thenReturn(Optional.of(transfer(TransferStatus.SOURCE_BALANCE_DECREASED)));

        mvc.perform(put("/v1/transfer/k1").contentType(MediaType.APPLICATION_JSON).content(REQUEST))
                .andExpect(status().isAccepted())
                .andExpect(header().string("Location", "/v1/transfer/k1"))
                .andExpect(jsonPath("$.status").value("SOURCE_BALANCE_DECREASED"))
                .andExpect(jsonPath("$.description").isNotEmpty());
    }

    @Test
    void getReportsTheStatusWithoutAdvancingTheTransfer() throws Exception {
        when(service.find("k1")).thenReturn(Optional.of(transfer(TransferStatus.CREATED)));

        mvc.perform(get("/v1/transfer/k1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CREATED"));
        verify(service, never()).transfer(any(), any());
    }

    @Test
    void getOfAnUnknownKeyIs404() throws Exception {
        when(service.find("nope")).thenReturn(Optional.empty());

        mvc.perform(get("/v1/transfer/nope")).andExpect(status().isNotFound());
    }

    private static TransferDto transfer(TransferStatus status) {
        TransferDto dto = new TransferDto();
        dto.setIdempotencyKey("k1");
        dto.setTransferStatus(status);
        return dto;
    }
}
