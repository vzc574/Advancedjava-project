package et.epl.service;

import et.epl.dto.AgentForm;
import et.epl.entity.Agent;
import et.epl.entity.enums.AgentStatus;
import et.epl.entity.enums.AuditAction;
import et.epl.repository.AgentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Players' agents (ADMIN). Agents are never deleted: they are suspended and reactivated.
 * Only REGISTERED agents can be chosen in a transfer (see {@link #requireRegistered(Integer)}).
 */
@Service
public class AgentService {

    private final AgentRepository agentRepository;
    private final AuditService auditService;

    public AgentService(AgentRepository agentRepository, AuditService auditService) {
        this.agentRepository = agentRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<Agent> all() {
        return agentRepository.findAllByOrderByFullNameAsc();
    }

    @Transactional(readOnly = true)
    public List<Agent> registered() {
        return agentRepository.findByStatusOrderByFullNameAsc(AgentStatus.REGISTERED);
    }

    @Transactional
    public Agent register(AgentForm form, Integer adminId, String ip) {
        String licence = form.getLicenceNo().trim().toUpperCase(java.util.Locale.ROOT);
        if (agentRepository.existsByLicenceNoIgnoreCase(licence)) {
            throw new BusinessRuleException(Msg.t("error.agent.anAgentWithLicenceNumber", licence));
        }
        Agent a = new Agent();
        a.setFullName(form.getFullName().trim());
        a.setLicenceNo(licence);
        a.setPhone(blankToNull(form.getPhone()));
        a.setEmail(blankToNull(form.getEmail()));
        a.setStatus(AgentStatus.REGISTERED);
        agentRepository.saveAndFlush(a);
        auditService.log(adminId, AuditAction.CREATE, "agents", a.getId(), null,
                AuditJson.of("fullName", a.getFullName(), "licenceNo", licence, "status", "REGISTERED"), ip);
        return a;
    }

    @Transactional
    public Agent suspend(Integer agentId, Integer adminId, String ip) {
        return change(agentId, AgentStatus.REGISTERED, AgentStatus.SUSPENDED, adminId, ip);
    }

    @Transactional
    public Agent reactivate(Integer agentId, Integer adminId, String ip) {
        return change(agentId, AgentStatus.SUSPENDED, AgentStatus.REGISTERED, adminId, ip);
    }

    private Agent change(Integer agentId, AgentStatus from, AgentStatus to, Integer adminId, String ip) {
        Agent a = agentRepository.findById(agentId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.agent.agentNotFound")));
        if (agentRepository.changeStatus(agentId, from, to) == 0) {
            throw new BusinessRuleException(Msg.t("error.agent.isAlready", a.getFullName(), a.getStatus()));
        }
        auditService.log(adminId, AuditAction.UPDATE, "agents", agentId, AuditJson.of("status", from),
                AuditJson.of("status", to), ip);
        return agentRepository.findById(agentId).orElseThrow();
    }

    /** The agent of a transfer must be REGISTERED (not suspended, existing). */
    @Transactional(readOnly = true)
    public Agent requireRegistered(Integer agentId) {
        Agent a = agentRepository.findById(agentId).orElseThrow(() -> new BusinessRuleException(Msg.t("error.agent.agentNotFound")));
        if (a.getStatus() != AgentStatus.REGISTERED) {
            throw new BusinessRuleException(Msg.t("error.agent.agentIsSuspendedAndCannot", a.getFullName()));
        }
        return a;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
