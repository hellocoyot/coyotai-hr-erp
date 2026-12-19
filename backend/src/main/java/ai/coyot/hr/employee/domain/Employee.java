package ai.coyot.hr.employee.domain;

import ai.coyot.hr.audit.Audited;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A person who works for the company: the personal part and the joining date. The job itself is in {@link EmployeeJob}. */
@Audited("Employee")
@Entity
@Table(name = "employees")
public class Employee extends EmployeeRecord {

    public enum Gender { MALE, FEMALE, OTHER, PREFER_NOT_TO_SAY }

    public enum MaritalStatus { SINGLE, MARRIED, DIVORCED, WIDOWED, PREFER_NOT_TO_SAY }

    private String employeeNumber;
    private String name;
    private String firstName;
    private String middleName;
    private String lastName;
    private LocalDate dateOfBirth;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private Gender gender;
    private String contactNumber;
    private String personalEmail;
    private String workEmail;
    private UUID photoFileId;
    private String bloodGroup;
    private String nationality;
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    private MaritalStatus maritalStatus;
    private String residentialAddress;
    private String permanentAddress;
    private String emergencyContactName;
    private String emergencyContactRelationship;
    private String emergencyContactPhone;
    private LocalDate dateOfJoining;
    private UUID userId;
    private String customValues = "{}";

    public static String fullName(String first, String middle, String last) {
        return Stream.of(first, middle, last).filter(part -> part != null && !part.isBlank())
                .map(String::strip).collect(Collectors.joining(" "));
    }

    public void setNames(String first, String middle, String last) {
        firstName = first.strip();
        middleName = middle == null || middle.isBlank() ? null : middle.strip();
        lastName = last.strip();
        name = fullName(firstName, middleName, lastName);
    }

    public String getEmployeeNumber() { return employeeNumber; }
    public void setEmployeeNumber(String value) { employeeNumber = value; }
    public String getName() { return name; }
    public String getFirstName() { return firstName; }
    public String getMiddleName() { return middleName; }
    public String getLastName() { return lastName; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(LocalDate value) { dateOfBirth = value; }
    public Gender getGender() { return gender; }
    public void setGender(Gender value) { gender = value; }
    public String getContactNumber() { return contactNumber; }
    public void setContactNumber(String value) { contactNumber = value; }
    public String getPersonalEmail() { return personalEmail; }
    public void setPersonalEmail(String value) { personalEmail = value; }
    public String getWorkEmail() { return workEmail; }
    public void setWorkEmail(String value) { workEmail = value; }
    public UUID getPhotoFileId() { return photoFileId; }
    public void setPhotoFileId(UUID value) { photoFileId = value; }
    public String getBloodGroup() { return bloodGroup; }
    public void setBloodGroup(String value) { bloodGroup = value; }
    public String getNationality() { return nationality; }
    public void setNationality(String value) { nationality = value; }
    public MaritalStatus getMaritalStatus() { return maritalStatus; }
    public void setMaritalStatus(MaritalStatus value) { maritalStatus = value; }
    public String getResidentialAddress() { return residentialAddress; }
    public void setResidentialAddress(String value) { residentialAddress = value; }
    public String getPermanentAddress() { return permanentAddress; }
    public void setPermanentAddress(String value) { permanentAddress = value; }
    public String getEmergencyContactName() { return emergencyContactName; }
    public void setEmergencyContactName(String value) { emergencyContactName = value; }
    public String getEmergencyContactRelationship() { return emergencyContactRelationship; }
    public void setEmergencyContactRelationship(String value) { emergencyContactRelationship = value; }
    public String getEmergencyContactPhone() { return emergencyContactPhone; }
    public void setEmergencyContactPhone(String value) { emergencyContactPhone = value; }
    public LocalDate getDateOfJoining() { return dateOfJoining; }
    public void setDateOfJoining(LocalDate value) { dateOfJoining = value; }
    public UUID getUserId() { return userId; }
    public void setUserId(UUID value) { userId = value; }
    public String getCustomValues() { return customValues; }
    public void setCustomValues(String value) { customValues = value; }
}
