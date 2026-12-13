
package site.easy.to.build.crm.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import site.easy.to.build.crm.dto.CustomerSummary;
import site.easy.to.build.crm.entity.*;
import site.easy.to.build.crm.google.model.calendar.EventDisplay;
import site.easy.to.build.crm.google.model.calendar.EventDisplayList;
import site.easy.to.build.crm.google.service.acess.GoogleAccessService;
import site.easy.to.build.crm.google.service.calendar.GoogleCalendarApiService;
import site.easy.to.build.crm.service.contract.ContractService;
import site.easy.to.build.crm.service.customer.CustomerLoginInfoService;
import site.easy.to.build.crm.service.customer.CustomerService;
import site.easy.to.build.crm.service.lead.LeadService;
import site.easy.to.build.crm.service.ticket.TicketService;
import site.easy.to.build.crm.service.weather.WeatherService;
import site.easy.to.build.crm.util.AuthenticationUtils;
import site.easy.to.build.crm.util.AuthorizationUtil;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Controller
public class HomePageController {

    private final TicketService ticketService;
    private final CustomerService customerService;
    private final ContractService contractService;
    private final LeadService leadService;
    private final WeatherService weatherService;
    private final AuthenticationUtils authenticationUtils;
    private final GoogleCalendarApiService googleCalendarApiService;
    private final CustomerLoginInfoService customerLoginInfoService;

    @Autowired
    public HomePageController(
            TicketService ticketService,
            CustomerService customerService,
            ContractService contractService,
            LeadService leadService,
            WeatherService weatherService,
            AuthenticationUtils authenticationUtils,
            GoogleCalendarApiService googleCalendarApiService,
            CustomerLoginInfoService customerLoginInfoService) {

        this.ticketService = ticketService;
        this.customerService = customerService;
        this.contractService = contractService;
        this.leadService = leadService;
        this.weatherService = weatherService;
        this.authenticationUtils = authenticationUtils;
        this.googleCalendarApiService = googleCalendarApiService;
        this.customerLoginInfoService = customerLoginInfoService;
    }

    @GetMapping("/")
    public String showHomePage(Model model, Authentication authentication) {

        if (authentication == null || !authentication.isAuthenticated()) {
            return "redirect:/login";
        }

        int userId = authenticationUtils.getLoggedInUserId(authentication);

        if (userId < 0) {
            return "redirect:/login";
        }

        WeatherData weatherData = weatherService.getWeatherData("cairo");

        List<Ticket> tickets;
        List<Lead> leads;
        List<Contract> contracts;

        long countTickets;
        long countLeads;
        long countContracts;

        if (AuthorizationUtil.hasRole(authentication, "ROLE_CUSTOMER")) {

            CustomerLoginInfo customerLoginInfo =
                    customerLoginInfoService.findById(userId);

            if (customerLoginInfo == null || customerLoginInfo.getEmail() == null) {
                return "redirect:/login";
            }

            Customer customer =
                    customerService.findByEmail(customerLoginInfo.getEmail());

            if (customer == null) {
                return "redirect:/login";
            }

            int customerId = customer.getCustomerId();

            tickets = ticketService.getRecentCustomerTickets(customerId, 10);
            countTickets = ticketService.countByCustomerCustomerId(customerId);

            leads = leadService.getRecentCustomerLeads(customerId, 10);
            countLeads = leadService.countByCustomerId(customerId);

            contracts = contractService.getRecentCustomerContracts(customerId, 10);
            countContracts = contractService.countByCustomerId(customerId);

        } else {

            tickets = ticketService.getRecentEmployeeTickets(userId, 10);
            leads = leadService.getRecentLeadsByEmployee(userId, 10);

            List<CustomerSummary> customers =
                    customerService.getRecentCustomers(userId, 10);

            contracts = contractService.getRecentContracts(userId, 10);

            countTickets = ticketService.countByEmployeeId(userId);
            countLeads = leadService.countByEmployeeId(userId);

            Long countCustomers = customerService.countByUserId(userId);
            countContracts = contractService.countByUserId(userId);

            List<EventDisplay> eventDisplays = null;
            boolean hasCalendarAccess = false;
            boolean isGoogleUser =
                    authentication.getPrincipal() instanceof OAuth2User;

            if (isGoogleUser && googleCalendarApiService != null) {

                OAuthUser oAuthUser =
                        authenticationUtils.getOAuthUserFromAuthentication(authentication);

                if (oAuthUser != null
                        && authenticationUtils.checkIfAppHasAccess(
                        GoogleAccessService.SCOPE_CALENDAR, oAuthUser)) {

                    try {
                        EventDisplayList eventDisplayList =
                                googleCalendarApiService.getEvents("primary", oAuthUser);

                        if (eventDisplayList != null) {
                            eventDisplays = eventDisplayList.getItems();
                            hasCalendarAccess = true;
                        }

                    } catch (IOException | GeneralSecurityException e) {
                        // Calendar is optional dashboard content.
                        // A calendar failure must not prevent the CRM dashboard from loading.
                        hasCalendarAccess = false;
                    }
                }
            }

            model.addAttribute("customers", customers);
            model.addAttribute("countCustomers", countCustomers);
            model.addAttribute("eventDisplays", eventDisplays);
            model.addAttribute("hasCalendarAccess", hasCalendarAccess);
            model.addAttribute("isGoogleUser", isGoogleUser);
        }

        model.addAttribute("tickets", tickets);
        model.addAttribute("leads", leads);
        model.addAttribute("contracts", contracts);
        model.addAttribute("weatherData", weatherData);
        model.addAttribute("countTickets", countTickets);
        model.addAttribute("countLeads", countLeads);
        model.addAttribute("countContracts", countContracts);

        return AuthorizationUtil.hasRole(authentication, "ROLE_CUSTOMER")
                ? "customer-dashboard"
                : "index";
    }
}
