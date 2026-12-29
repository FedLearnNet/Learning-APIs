package bio.cosy.feddb.core.services.orch.dto;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class SystemComputingInfoDTO {
    CpuComputingInfoDTO cpuDetails;
    RamComputingInfoDTO ramDetails;
    private String flNetSoftwareVersion;
    private Boolean gpuAvailable;
    private List<GPUComputingInfoDTO> gpuHardwareInfo;

    public void setGPU(List<GPUComputingInfoDTO> gpuHardwareInfo) {
        if (gpuHardwareInfo == null || gpuHardwareInfo.isEmpty()) {
            this.gpuAvailable = false;
            this.gpuHardwareInfo = new ArrayList<>();
        } else {
            this.gpuAvailable = true;
            this.gpuHardwareInfo = new ArrayList<>(gpuHardwareInfo);
        }
    }

}
