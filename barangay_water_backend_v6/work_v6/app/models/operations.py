import uuid
from datetime import datetime
from decimal import Decimal
from sqlalchemy import Boolean, CheckConstraint, DateTime, ForeignKey, ForeignKeyConstraint, Index, LargeBinary, Numeric, String, Text, UniqueConstraint, func, text, JSON
from sqlalchemy.dialects.postgresql import UUID
from sqlalchemy.orm import Mapped, mapped_column
from app.db.base import Base

class Consumer(Base):
    __tablename__ = "consumers"
    __table_args__ = (
        UniqueConstraint("association_id", "account_number", name="uq_consumer_account_per_association"),
        UniqueConstraint("association_id", "id", name="uq_consumer_association_id"),
    )
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    account_number: Mapped[str] = mapped_column(String(40), nullable=False)
    first_name: Mapped[str] = mapped_column(String(100), nullable=False)
    middle_name: Mapped[str | None] = mapped_column(String(100))
    last_name: Mapped[str] = mapped_column(String(100), nullable=False)
    address: Mapped[str] = mapped_column(String(500), nullable=False)
    sitio_purok: Mapped[str | None] = mapped_column(String(160))
    contact_number: Mapped[str | None] = mapped_column(String(40))
    status: Mapped[str] = mapped_column(String(40), default="active", nullable=False)
    show_meter_photo: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    selfie_image: Mapped[bytes | None] = mapped_column(LargeBinary)
    selfie_content_type: Mapped[str | None] = mapped_column(String(80))
    selfie_uploaded_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    selfie_uploaded_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())

class WaterMeter(Base):
    __tablename__ = "water_meters"
    __table_args__ = (
        Index("uq_current_meter_per_consumer", "association_id", "consumer_id",
              unique=True, postgresql_where=text("is_current = true")),
        ForeignKeyConstraint(["association_id", "consumer_id"],
                             ["consumers.association_id", "consumers.id"],
                             name="fk_meter_consumer_same_association"),
    )
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    installed_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    removed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    initial_reading: Mapped[Decimal] = mapped_column(Numeric(14, 3), default=0, nullable=False)
    final_reading: Mapped[Decimal | None] = mapped_column(Numeric(14, 3))
    replacement_reason: Mapped[str | None] = mapped_column(Text)
    is_current: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)

class BillingPeriod(Base):
    __tablename__ = "billing_periods"
    __table_args__ = (UniqueConstraint("association_id", "period_code", name="uq_billing_period_association"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    period_code: Mapped[str] = mapped_column(String(30), nullable=False)
    starts_on: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    ends_on: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    status: Mapped[str] = mapped_column(String(30), default="open", nullable=False)

class MeterReading(Base):
    __tablename__ = "meter_readings"
    __table_args__ = (UniqueConstraint("association_id", "consumer_id", "billing_period_id", name="uq_reading_consumer_period"),
                      CheckConstraint("current_reading >= 0", name="ck_reading_nonnegative"))
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    client_transaction_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), unique=True, nullable=False, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    billing_period_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("billing_periods.id", ondelete="RESTRICT"), nullable=False, index=True)
    meter_reader_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    previous_reading: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    current_reading: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    device_captured_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    received_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    sync_status: Mapped[str] = mapped_column(String(30), default="synced", nullable=False)
    comment: Mapped[str | None] = mapped_column(Text)

class RatePlan(Base):
    __tablename__ = "rate_plans"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    name: Mapped[str] = mapped_column(String(120), nullable=False)
    version: Mapped[int] = mapped_column(default=1, nullable=False)
    rate_per_cubic_meter: Mapped[Decimal] = mapped_column(Numeric(12, 2), nullable=False)
    minimum_charge: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=0, nullable=False)
    maintenance_fee: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=0, nullable=False)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)

class Bill(Base):
    __tablename__ = "bills"
    __table_args__ = (UniqueConstraint("association_id", "consumer_id", "billing_period_id", name="uq_bill_consumer_period"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    billing_period_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("billing_periods.id", ondelete="RESTRICT"), nullable=False)
    meter_reading_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("meter_readings.id", ondelete="RESTRICT"), nullable=False)
    rate_plan_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("rate_plans.id", ondelete="RESTRICT"), nullable=False)
    rate_snapshot: Mapped[str] = mapped_column(Text, nullable=False)
    total_amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)
    issued_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    due_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    status: Mapped[str] = mapped_column(String(30), default="issued", nullable=False)

class BillItem(Base):
    __tablename__ = "bill_items"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    bill_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bills.id", ondelete="RESTRICT"), nullable=False, index=True)
    description: Mapped[str] = mapped_column(String(180), nullable=False)
    quantity: Mapped[Decimal] = mapped_column(Numeric(14, 3), default=1, nullable=False)
    unit_price: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)


class AssociationPaymentSettings(Base):
    __tablename__ = "association_payment_settings"
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), primary_key=True)
    gcash_number: Mapped[str | None] = mapped_column(String(40))
    maya_number: Mapped[str | None] = mapped_column(String(40))
    updated_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False)


class Payment(Base):
    __tablename__ = "payments"
    __table_args__ = (CheckConstraint("amount > 0", name="ck_payment_positive"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    client_transaction_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), unique=True, nullable=False, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    recorded_by_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)
    method: Mapped[str] = mapped_column(String(20), nullable=False)
    status: Mapped[str] = mapped_column(String(30), default="pending", nullable=False)
    transaction_reference: Mapped[str | None] = mapped_column(String(160))
    proof_reference: Mapped[str | None] = mapped_column(String(500))
    proof_image: Mapped[bytes | None] = mapped_column(LargeBinary)
    proof_content_type: Mapped[str | None] = mapped_column(String(80))
    verified_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    verified_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    verification_note: Mapped[str | None] = mapped_column(Text)
    target_bill_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("bills.id", ondelete="RESTRICT"))
    device_captured_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    received_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())

class PaymentAllocation(Base):
    __tablename__ = "payment_allocations"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    payment_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("payments.id", ondelete="RESTRICT"), nullable=False, index=True)
    bill_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bills.id", ondelete="RESTRICT"), nullable=False, index=True)
    amount_applied: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)

class AuditLog(Base):
    __tablename__ = "audit_logs"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), index=True)
    actor_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    action: Mapped[str] = mapped_column(String(120), nullable=False)
    entity_type: Mapped[str] = mapped_column(String(100), nullable=False)
    entity_id: Mapped[str] = mapped_column(String(80), nullable=False)
    change_summary: Mapped[str | None] = mapped_column(Text)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())

class ReadingDevice(Base):
    __tablename__ = "reading_devices"
    __table_args__ = (UniqueConstraint("association_id", "device_key", name="uq_reading_device_association_key"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False, index=True)
    device_key: Mapped[str] = mapped_column(String(120), nullable=False)
    device_name: Mapped[str] = mapped_column(String(160), nullable=False)
    status: Mapped[str] = mapped_column(String(20), default="pending", nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    authorized_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    authorized_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    last_seen_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

class ReadingSubmission(Base):
    __tablename__ = "reading_submissions"
    __table_args__ = (UniqueConstraint("client_submission_id", name="uq_reading_submission_client_id"),
                      CheckConstraint("previous_reading >= 0 AND current_reading >= 0", name="ck_submission_readings_nonnegative"))
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    client_submission_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), nullable=False)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    billing_period_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("billing_periods.id", ondelete="RESTRICT"), nullable=False, index=True)
    meter_reader_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    device_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("reading_devices.id", ondelete="RESTRICT"))
    previous_reading: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    current_reading: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    device_captured_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    received_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    status: Mapped[str] = mapped_column(String(30), default="PENDING", nullable=False)
    linked_reading_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("meter_readings.id", ondelete="RESTRICT"))
    initial_current_reading: Mapped[Decimal | None] = mapped_column(Numeric(14, 3))
    local_edit_history: Mapped[list | None] = mapped_column(JSON)
    photo_reference: Mapped[str | None] = mapped_column(String(500))
    photo_image: Mapped[bytes | None] = mapped_column(LargeBinary)
    photo_content_type: Mapped[str | None] = mapped_column(String(80))
    comment: Mapped[str | None] = mapped_column(Text)
    resolution_note: Mapped[str | None] = mapped_column(Text)

class ReadingCorrection(Base):
    __tablename__ = "reading_corrections"
    __table_args__ = (UniqueConstraint("client_correction_id", name="uq_reading_correction_client_id"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    client_correction_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), nullable=True)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    reading_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("meter_readings.id", ondelete="RESTRICT"), nullable=False, index=True)
    requested_by_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    reviewed_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    old_value: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    new_value: Mapped[Decimal] = mapped_column(Numeric(14, 3), nullable=False)
    reason: Mapped[str] = mapped_column(Text, nullable=False)
    edit_number: Mapped[int] = mapped_column(nullable=False)
    requires_approval: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    status: Mapped[str] = mapped_column(String(20), default="APPLIED", nullable=False)
    device_captured_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    requested_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    reviewed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))
    applied_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

class ReadingSyncEvent(Base):
    __tablename__ = "reading_sync_events"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    submission_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("reading_submissions.id", ondelete="RESTRICT"))
    actor_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    event_type: Mapped[str] = mapped_column(String(40), nullable=False)
    details: Mapped[str | None] = mapped_column(Text)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())

class ReadingRequest(Base):
    __tablename__ = "reading_requests"
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"))
    requested_by_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    task_description: Mapped[str] = mapped_column(String(500), nullable=False)
    status: Mapped[str] = mapped_column(String(20), default="OPEN", nullable=False)
    requested_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())
    completed_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True))

class ReaderConsumerAssignment(Base):
    __tablename__ = "reader_consumer_assignments"
    __table_args__ = (UniqueConstraint("association_id", "reader_user_id", "consumer_id", name="uq_reader_consumer_assignment"),)
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    reader_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False, index=True)
    consumer_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("consumers.id", ondelete="RESTRICT"), nullable=False, index=True)
    assigned_by_user_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now())


class AssociationBillingSettings(Base):
    __tablename__ = "association_billing_settings"
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), primary_key=True)
    grace_period_days: Mapped[int] = mapped_column(default=0, nullable=False)
    penalty_type: Mapped[str] = mapped_column(String(20), default="flat", nullable=False)
    penalty_value: Mapped[Decimal] = mapped_column(Numeric(12, 2), default=0, nullable=False)
    updated_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), onupdate=func.now(), nullable=False)


class BillPenalty(Base):
    __tablename__ = "bill_penalties"
    __table_args__ = (
        CheckConstraint("amount > 0", name="ck_bill_penalty_positive"),
        CheckConstraint("penalty_type IN ('automatic', 'manual')", name="ck_bill_penalty_type"),
        Index("uq_one_automatic_penalty_per_bill", "bill_id", unique=True,
              postgresql_where=text("penalty_type = 'automatic'")),
    )
    id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), primary_key=True, default=uuid.uuid4)
    association_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("associations.id", ondelete="RESTRICT"), nullable=False, index=True)
    bill_id: Mapped[uuid.UUID] = mapped_column(UUID(as_uuid=True), ForeignKey("bills.id", ondelete="RESTRICT"), nullable=False, index=True)
    amount: Mapped[Decimal] = mapped_column(Numeric(14, 2), nullable=False)
    penalty_type: Mapped[str] = mapped_column(String(20), nullable=False)
    description: Mapped[str] = mapped_column(String(500), nullable=False)
    days_overdue: Mapped[int | None] = mapped_column()
    created_by_user_id: Mapped[uuid.UUID | None] = mapped_column(UUID(as_uuid=True), ForeignKey("users.id", ondelete="RESTRICT"))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)
